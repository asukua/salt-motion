package dev.saltmotion.interop

import dev.saltmotion.MotionSettings
import dev.saltmotion.PluginLog
import dev.saltmotion.am.AlbumKey
import dev.saltmotion.artwork.PreparedMotion
import dev.saltmotion.editor.CoverStudio
import dev.saltmotion.editor.SavedCover
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Feeds locally cached animated cover MP4 files to AMLL into SPW's rebuilt player page
 * via its Protocol 1 JMX CoverReceiver MBean, without decoding frames on Salt Motion's side.
 */
internal class AmllCoverBridge(
    private val currentTrack: () -> TrackInfo?,
    private val settings: () -> MotionSettings,
    private val savedCover: (String) -> SavedCover?,
    private val prepare: suspend (AlbumKey, MotionSettings) -> PreparedMotion?,
    private val nativeCoverAttached: () -> Boolean,
    private val client: AmllCoverClient,
    private val mergedRoot: Path?,
    private val log: PluginLog,
    private val pollIntervalMs: Long = 350L,
    private val retryIntervalMs: Long = 60_000L,
    private val quickRetryIntervalMs: Long = 1_500L,
    private val nowMs: () -> Long = System::currentTimeMillis,
) : AutoCloseable {
    internal data class TrackInfo(
        val id: String,
        val path: String,
        val artist: String,
        val albumArtist: String,
        val album: String,
    )
    internal data class TrackRef(val id: String, val path: String)
    private data class Desired(val track: TrackRef, val album: AlbumKey, val options: MotionSettings, val mode: String)
    private data class Submitted(val desired: Desired, val video: Path)

    private val lock = Any()
    private val closed = AtomicBoolean(false)
    private var scheduler: ScheduledExecutorService? = null
    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread(task, "SaltMotion-amll-io").apply {
            isDaemon = true
            contextClassLoader = ClassLoader.getPlatformClassLoader()
        }
    }
    private var generation = 0L
    private var pending: Future<*>? = null
    private var lastDesired: Desired? = null
    private var retryAtMs = 0L
    private var quickRetries = 0
    private var submitted: Submitted? = null
    private var receiverSeen = false

    @Synchronized
    fun start() {
        if (closed.get() || scheduler != null) return
        val scheduled = Executors.newSingleThreadScheduledExecutor { task ->
            Thread(task, "SaltMotion-amll-poll").apply {
                isDaemon = true
                contextClassLoader = ClassLoader.getPlatformClassLoader()
            }
        }
        scheduler = scheduled
        scheduled.scheduleWithFixedDelay({
            runCatching { pollOnce() }.onFailure { error ->
                if (!closed.get()) log.logOnce("amll-poll-error", "AMLL cover poll failed: ${log.describe(error)}")
            }
        }, 0L, pollIntervalMs, TimeUnit.MILLISECONDS)
    }

    internal fun pollOnce() {
        if (closed.get()) return
        val receiverActive = client.isReceiverActive()
        if (!receiverActive) {
            synchronized(lock) {
                if (receiverSeen) {
                    receiverSeen = false
                    log.log("AMLL CoverReceiver inactive or unregistered")
                }
                cancelInFlightLocked()
                submitted = null
                lastDesired = null
                quickRetries = 0
            }
            return
        }
        synchronized(lock) {
            if (!receiverSeen) {
                receiverSeen = true
                log.log("AMLL CoverReceiver detected (protocol ${AmllCoverClient.PROTOCOL_VERSION})")
            }
        }
        val rebuiltActive = client.isRebuiltPlayerActive()
        val shouldDrive = rebuiltActive == true || !nativeCoverAttached()
        if (!shouldDrive) {
            val toClear = synchronized(lock) {
                cancelInFlightLocked()
                lastDesired = null
                quickRetries = 0
                val previous = submitted
                submitted = null
                previous
            }
            if (toClear != null) {
                client.clearCover(toClear.desired.track.id, toClear.desired.track.path)
            }
            return
        }
        val track = currentTrack()
        val trackRef = track?.let { TrackRef(it.id, it.path) }?.takeIf { it.id.isNotBlank() || it.path.isNotBlank() }
        if (track == null || trackRef == null) {
            synchronized(lock) {
                cancelInFlightLocked()
                submitted = null
                lastDesired = null
                quickRetries = 0
            }
            return
        }
        val saved = savedCover(track.path)
        val album = CoverStudio.effectiveAlbum(track.albumArtist.ifBlank { track.artist }, track.album, saved?.motionRef)
        val base = settings()
        val options = when {
            saved == null -> base
            saved.motionRef == null || album == null -> base.copy(enabled = false)
            else -> base.copy(bindings = "${album.artist} | ${album.album} = ${saved.motionRef}")
        }
        val mode = if (saved?.motionRef != null) AmllCoverClient.MODE_REPLACE else AmllCoverClient.MODE_SLEEVE
        val desired = if (options.enabled && album != null) Desired(trackRef, album, options, mode) else null
        var clearTrack: TrackRef? = null
        var launchTicket: Long? = null
        synchronized(lock) {
            if (closed.get()) return
            if (submitted != null && submitted?.desired?.track != trackRef) {
                // AMLL automatically invalidates previous track entries on track change.
                submitted = null
            }
            if (desired == null) {
                cancelInFlightLocked()
                lastDesired = null
                quickRetries = 0
                if (submitted?.desired?.track == trackRef) {
                    clearTrack = trackRef
                    submitted = null
                }
                return@synchronized
            }
            if (submitted?.desired == desired) {
                return@synchronized
            }
            val now = nowMs()
            val sameRequest = desired == lastDesired
            if (sameRequest && (pending?.isDone == false || now < retryAtMs)) {
                return@synchronized
            }
            cancelInFlightLocked()
            if (!sameRequest) quickRetries = 0
            lastDesired = desired
            retryAtMs = now + retryIntervalMs
            launchTicket = generation
        }
        clearTrack?.let { ref ->
            if (client.clearCover(ref.id, ref.path)) {
                log.log("AMLL cover cleared")
            }
            return
        }
        val ticket = launchTicket ?: return
        val request = desired ?: return
        val task = runCatching {
            worker.submit { resolveAndSubmit(request, ticket) }
        }.getOrNull() ?: return
        synchronized(lock) {
            if (closed.get() || generation != ticket) {
                task.cancel(true)
            } else {
                pending = task
            }
        }
    }

    private fun resolveAndSubmit(desired: Desired, ticket: Long) {
        try {
            val prepared = runBlocking { prepare(desired.album, desired.options) }
            if (closed.get() || Thread.currentThread().isInterrupted) return
            if (prepared == null) {
                val clearPrevious = synchronized(lock) {
                    if (generation != ticket) return
                    val previous = submitted?.takeIf { it.desired.track == desired.track }
                    if (previous != null) submitted = null
                    previous
                }
                if (clearPrevious != null) {
                    client.clearCover(desired.track.id, desired.track.path)
                }
                log.log("AMLL cover: no motion cover resolved for album=${desired.album.artist} | ${desired.album.album}")
                return
            }
            val video = AmllCoverVideo.resolve(prepared, mergedRoot)
            if (video == null) {
                log.log("AMLL cover skipped: local playable mp4 unavailable for album=${prepared.motion.albumId}")
                return
            }
            val stillValid = synchronized(lock) { !closed.get() && generation == ticket }
            if (!stillValid) return
            val playing = currentTrack()
            if (playing == null || playing.id != desired.track.id || playing.path != desired.track.path) return
            val accepted = client.submitCover(desired.track.id, desired.track.path, video, desired.mode)
            synchronized(lock) {
                if (closed.get() || generation != ticket) return
                if (accepted) {
                    submitted = Submitted(desired, video)
                    quickRetries = 0
                    log.log("AMLL cover submitted album=${prepared.motion.albumId} mode=${desired.mode} file=${video.fileName}")
                } else {
                    if (quickRetries < 3) {
                        quickRetries++
                        retryAtMs = nowMs() + quickRetryIntervalMs
                    }
                    log.log("AMLL cover submission rejected for album=${prepared.motion.albumId}; will retry")
                }
            }
        } catch (_: CancellationException) {
            // Cancelled due to track/settings change or bridge shutdown.
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        } catch (error: Exception) {
            if (!closed.get()) {
                log.log("AMLL cover preparation failed: ${error.javaClass.simpleName}")
            }
        }
    }

    private fun cancelInFlightLocked() {
        generation++
        pending?.cancel(true)
        pending = null
    }

    internal fun awaitIdle(timeoutMs: Long = 5_000L) {
        val future = synchronized(lock) { pending } ?: return
        runCatching { future.get(timeoutMs, TimeUnit.MILLISECONDS) }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        val toClear = synchronized(lock) {
            cancelInFlightLocked()
            val previous = submitted
            submitted = null
            lastDesired = null
            previous
        }
        synchronized(this) {
            scheduler?.shutdownNow()
            scheduler = null
        }
        worker.shutdownNow()
        if (toClear != null) {
            runCatching {
                if (client.isReceiverActive()) {
                    client.clearCover(toClear.desired.track.id, toClear.desired.track.path)
                }
            }
        }
    }
}
