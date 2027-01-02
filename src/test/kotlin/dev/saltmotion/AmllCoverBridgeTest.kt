package dev.saltmotion

import dev.saltmotion.am.AlbumKey
import dev.saltmotion.am.AlbumMotion
import dev.saltmotion.am.AppleTransport
import dev.saltmotion.am.WebResponse
import dev.saltmotion.artwork.HlsVariants
import dev.saltmotion.artwork.MotionVideoCache
import dev.saltmotion.artwork.PreparedMotion
import dev.saltmotion.editor.SavedCover
import dev.saltmotion.interop.AmllCoverBridge
import dev.saltmotion.interop.AmllCoverClient
import dev.saltmotion.interop.AmllCoverVideo
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.management.MBeanServerFactory
import javax.management.StandardMBean
import kotlin.test.*

class AmllCoverBridgeTest {
    interface FakeCoverReceiverMBean {
        fun getProtocolVersion(): Int
        fun isActive(): Boolean
        fun submitCover(providerId: String?, trackId: String?, audioPath: String?, videoPath: String?): Boolean
        fun submitCoverWithMode(providerId: String?, trackId: String?, audioPath: String?, videoPath: String?, mode: String?): Boolean
        fun clearCover(providerId: String?, trackId: String?, audioPath: String?): Boolean
    }

    interface LegacyCoverReceiverMBean {
        fun getProtocolVersion(): Int
        fun isActive(): Boolean
        fun submitCover(providerId: String?, trackId: String?, audioPath: String?, videoPath: String?): Boolean
        fun clearCover(providerId: String?, trackId: String?, audioPath: String?): Boolean
    }

    interface FakeRebuiltPlayerMBean {
        fun isActive(): Boolean
        fun getPanelApiVersion(): Int
        fun getSpectrumApiVersion(): Int
    }

    private data class Submission(val provider: String?, val trackId: String?, val audioPath: String?, val videoPath: String?, val mode: String?)

    private class FakeCoverReceiver(
        var version: Int = 1,
        var activeFlag: Boolean = true,
        var acceptSubmit: () -> Boolean = { true },
    ) : FakeCoverReceiverMBean {
        val submissions = mutableListOf<Submission>()
        val clears = mutableListOf<Triple<String?, String?, String?>>()
        override fun getProtocolVersion() = version
        override fun isActive() = activeFlag
        override fun submitCover(providerId: String?, trackId: String?, audioPath: String?, videoPath: String?): Boolean =
            submitCoverWithMode(providerId, trackId, audioPath, videoPath, "sleeve")
        override fun submitCoverWithMode(providerId: String?, trackId: String?, audioPath: String?, videoPath: String?, mode: String?): Boolean {
            if (!activeFlag || !acceptSubmit()) return false
            submissions += Submission(providerId, trackId, audioPath, videoPath, mode)
            return true
        }
        override fun clearCover(providerId: String?, trackId: String?, audioPath: String?): Boolean {
            if (!activeFlag) return false
            clears += Triple(providerId, trackId, audioPath)
            return true
        }
    }

    private class LegacyCoverReceiver : LegacyCoverReceiverMBean {
        val submissions = mutableListOf<Submission>()
        override fun getProtocolVersion() = 1
        override fun isActive() = true
        override fun submitCover(providerId: String?, trackId: String?, audioPath: String?, videoPath: String?): Boolean {
            submissions += Submission(providerId, trackId, audioPath, videoPath, null)
            return true
        }
        override fun clearCover(providerId: String?, trackId: String?, audioPath: String?) = true
    }

    private class FakeRebuiltPlayer(var activeFlag: Boolean = true) : FakeRebuiltPlayerMBean {
        override fun isActive() = activeFlag
        override fun getPanelApiVersion() = 1
        override fun getSpectrumApiVersion() = 1
    }

    private fun prepareCachedSingleAsset(root: Path, albumId: String): PreparedMotion {
        val url = "https://mvod.itunes.apple.com/album/$albumId/video.m3u8"
        val playlist = "#EXTM3U\n#EXT-X-MAP:URI=\"video.mp4\",BYTERANGE=\"12@0\"\n#EXTINF:5,\n#EXT-X-BYTERANGE:20@12\nvideo.mp4\n#EXT-X-ENDLIST\n"
        val key = AlbumKey("Artist", "Album-$albumId")
        val settings = MotionSettings()
        val motion = AlbumMotion(albumId, "https://music.apple.com/us/album/album/$albumId", url)
        val stream = HlsVariants.Stream(url, 30.0, 2160, 2160, "hvc1", 25_000_000)
        val payload = ByteArray(32) { (it + 1).toByte() }
        return MotionVideoCache(
            root,
            AppleTransport { _, _, _ -> WebResponse(200, playlist) },
            { _, path, _ -> Files.write(path, payload); payload.size.toLong() },
            PluginLog(null),
        ).use { it.store(key, settings, motion, stream) }
    }

    @Test
    fun singleAssetCachedPlaylistResolvesDirectlyToAssetMp4() {
        val root = Files.createTempDirectory("amll-single-asset")
        val merged = root.resolve("merged")
        val prepared = prepareCachedSingleAsset(root.resolve("cache"), "123")
        val resolved = assertNotNull(AmllCoverVideo.resolve(prepared, merged))
        assertEquals("asset-000.mp4", resolved.fileName.toString())
        assertTrue(Files.isRegularFile(resolved))
        assertFalse(Files.exists(merged))
        assertNull(AmllCoverVideo.resolve(prepared.copy(cached = false), merged))
    }

    @Test
    fun multiSegmentPlaylistAssemblesContiguousMp4AtomicallyAndReusesIt() {
        val root = Files.createTempDirectory("amll-multi-segment")
        val albumDir = root.resolve("cache/456")
        val mergedRoot = root.resolve("amll-cache")
        Files.createDirectories(albumDir)
        Files.write(albumDir.resolve("asset-000.mp4"), byteArrayOf(1, 2, 3, 4))
        Files.write(albumDir.resolve("asset-001.mp4"), byteArrayOf(5, 6, 7))
        Files.write(albumDir.resolve("asset-002.mp4"), byteArrayOf(99, 98, 8, 9, 10, 11, 97))
        val playlist = albumDir.resolve("video.m3u8")
        Files.writeString(
            playlist,
            """
            #EXTM3U
            #EXT-X-MAP:URI="asset-000.mp4"
            #EXTINF:3.0,
            asset-001.mp4
            #EXTINF:3.0,
            #EXT-X-BYTERANGE:4@2
            asset-002.mp4
            #EXT-X-ENDLIST
            """.trimIndent(),
        )
        val prepared = PreparedMotion(
            AlbumMotion("456", "https://music.apple.com/us/album/x/456", playlist.toString()),
            HlsVariants.Stream(playlist.toString(), 24.0, 1080, 1080, "avc1", 5_000_000),
            cached = true,
        )
        val first = assertNotNull(AmllCoverVideo.resolve(prepared, mergedRoot))
        assertTrue(first.fileName.toString().endsWith(".mp4"))
        assertContentEquals(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11), Files.readAllBytes(first))
        val mtime = Files.getLastModifiedTime(first)
        val second = assertNotNull(AmllCoverVideo.resolve(prepared, mergedRoot))
        assertEquals(first, second)
        assertEquals(mtime, Files.getLastModifiedTime(second))
    }

    @Test
    fun clientSubmitsWithModeAndFallsBackToLegacyReceiverWithoutModeOperation() {
        val server = MBeanServerFactory.newMBeanServer()
        try {
            val client = AmllCoverClient(server)
            val video = Files.createTempFile("amll-client-test", ".mp4")
            assertFalse(client.isReceiverActive())
            assertNull(client.isRebuiltPlayerActive())

            val modern = FakeCoverReceiver(version = 2, activeFlag = true)
            server.registerMBean(StandardMBean(modern, FakeCoverReceiverMBean::class.java, false), AmllCoverClient.COVER_RECEIVER_NAME)
            assertFalse(client.isReceiverActive(), "Unsupported protocol version must be rejected")

            modern.version = 1
            modern.activeFlag = false
            assertFalse(client.isReceiverActive(), "Inactive receiver must not accept submissions")

            modern.activeFlag = true
            assertTrue(client.isReceiverActive())
            assertTrue(client.submitCover("id-1", "D:/music/a.flac", video, AmllCoverClient.MODE_REPLACE))
            assertEquals(1, modern.submissions.size)
            assertEquals(AmllCoverClient.PROVIDER_ID, modern.submissions[0].provider)
            assertEquals(AmllCoverClient.MODE_REPLACE, modern.submissions[0].mode)
            assertEquals(video.toAbsolutePath().normalize().toString(), modern.submissions[0].videoPath)

            server.unregisterMBean(AmllCoverClient.COVER_RECEIVER_NAME)
            val legacy = LegacyCoverReceiver()
            server.registerMBean(StandardMBean(legacy, LegacyCoverReceiverMBean::class.java, false), AmllCoverClient.COVER_RECEIVER_NAME)
            assertTrue(client.submitCover("id-1", "D:/music/a.flac", video, AmllCoverClient.MODE_SLEEVE))
            assertEquals(1, legacy.submissions.size)
            assertNull(legacy.submissions[0].mode)
        } finally {
        }
    }

    @Test
    fun bridgeSubmitsOnRebuiltPlayerClearsOnDisableAndResubmitsAfterAmllRestart() {
        val server = MBeanServerFactory.newMBeanServer()
        val root = Files.createTempDirectory("amll-bridge-lifecycle")
        val prepared = prepareCachedSingleAsset(root.resolve("cache"), "123")
        val receiver = FakeCoverReceiver()
        val rebuilt = FakeRebuiltPlayer(true)
        server.registerMBean(StandardMBean(receiver, FakeCoverReceiverMBean::class.java, false), AmllCoverClient.COVER_RECEIVER_NAME)
        server.registerMBean(StandardMBean(rebuilt, FakeRebuiltPlayerMBean::class.java, false), AmllCoverClient.REBUILT_PLAYER_NAME)

        var track: AmllCoverBridge.TrackInfo? = AmllCoverBridge.TrackInfo("track-a", "D:/music/a.flac", "Artist", "Artist", "Album")
        var settings = MotionSettings(enabled = true)
        val prepareCalls = AtomicInteger(0)

        val bridge = AmllCoverBridge(
            currentTrack = { track },
            settings = { settings },
            savedCover = { null },
            prepare = { _, _ -> prepareCalls.incrementAndGet(); prepared },
            nativeCoverAttached = { false },
            client = AmllCoverClient(server),
            mergedRoot = root.resolve("amll-cache"),
            log = PluginLog(null),
        )
        try {
            bridge.pollOnce()
            bridge.awaitIdle()
            assertEquals(1, receiver.submissions.size)
            assertEquals(AmllCoverClient.MODE_SLEEVE, receiver.submissions[0].mode)
            assertEquals("track-a", receiver.submissions[0].trackId)

            // Polling again for the same unchanged track does not re-prepare or re-submit.
            bridge.pollOnce()
            bridge.awaitIdle()
            assertEquals(1, prepareCalls.get())
            assertEquals(1, receiver.submissions.size)

            // Disabling Salt Motion withdraws the submitted cover.
            settings = settings.copy(enabled = false)
            bridge.pollOnce()
            assertEquals(1, receiver.clears.size)
            assertEquals("track-a", receiver.clears[0].second)

            // Re-enabling re-submits.
            settings = settings.copy(enabled = true)
            bridge.pollOnce()
            bridge.awaitIdle()
            assertEquals(2, receiver.submissions.size)

            // Simulating AMLL stop & restart re-submits when CoverReceiver returns.
            server.unregisterMBean(AmllCoverClient.COVER_RECEIVER_NAME)
            bridge.pollOnce()
            server.registerMBean(StandardMBean(receiver, FakeCoverReceiverMBean::class.java, false), AmllCoverClient.COVER_RECEIVER_NAME)
            bridge.pollOnce()
            bridge.awaitIdle()
            assertEquals(3, receiver.submissions.size)

            // Closing Salt Motion clears the active cover from AMLL.
            bridge.close()
            assertEquals(2, receiver.clears.size)
        } finally {
            bridge.close()
        }
    }

    @Test
    fun bridgeRespectsCustomCoverStudioOverridesAndStaticReplacement() {
        val server = MBeanServerFactory.newMBeanServer()
        val root = Files.createTempDirectory("amll-bridge-studio")
        val autoPrepared = prepareCachedSingleAsset(root.resolve("cache"), "111")
        val customPrepared = prepareCachedSingleAsset(root.resolve("cache"), "999")
        val receiver = FakeCoverReceiver()
        server.registerMBean(StandardMBean(receiver, FakeCoverReceiverMBean::class.java, false), AmllCoverClient.COVER_RECEIVER_NAME)

        val track = AmllCoverBridge.TrackInfo("track-a", "D:/music/a.flac", "Artist", "Artist", "Album")
        var saved: SavedCover? = null

        val bridge = AmllCoverBridge(
            currentTrack = { track },
            settings = { MotionSettings(enabled = true) },
            savedCover = { saved },
            prepare = { album, opts ->
                val ref = opts.binding(album).second?.id
                if (ref == "999") customPrepared else autoPrepared
            },
            nativeCoverAttached = { false },
            client = AmllCoverClient(server),
            mergedRoot = root.resolve("amll-cache"),
            log = PluginLog(null),
        )
        try {
            bridge.pollOnce()
            bridge.awaitIdle()
            assertEquals(1, receiver.submissions.size)
            assertEquals(AmllCoverClient.MODE_SLEEVE, receiver.submissions.last().mode)
            assertTrue(receiver.submissions.last().videoPath!!.contains("111"))

            // Applying a custom animated cover switches to replace mode with the chosen album.
            saved = SavedCover("abc.jpg", "Apple Music", "999")
            bridge.pollOnce()
            bridge.awaitIdle()
            assertEquals(2, receiver.submissions.size)
            assertEquals(AmllCoverClient.MODE_REPLACE, receiver.submissions.last().mode)
            assertTrue(receiver.submissions.last().videoPath!!.contains("999"))

            // Applying a static custom cover withdraws the animated cover from AMLL.
            saved = SavedCover("abc.jpg", "本地", null)
            bridge.pollOnce()
            assertEquals(1, receiver.clears.size)
            assertEquals("track-a", receiver.clears[0].second)
        } finally {
            bridge.close()
        }
    }

    @Test
    fun bridgeSkipsWhenNativeCoverActiveAndRebuiltPlayerOffThenTakesOverWhenRebuiltEnabled() {
        val server = MBeanServerFactory.newMBeanServer()
        val root = Files.createTempDirectory("amll-bridge-mode-switch")
        val prepared = prepareCachedSingleAsset(root.resolve("cache"), "222")
        val receiver = FakeCoverReceiver()
        val rebuilt = FakeRebuiltPlayer(false)
        server.registerMBean(StandardMBean(receiver, FakeCoverReceiverMBean::class.java, false), AmllCoverClient.COVER_RECEIVER_NAME)
        server.registerMBean(StandardMBean(rebuilt, FakeRebuiltPlayerMBean::class.java, false), AmllCoverClient.REBUILT_PLAYER_NAME)

        val track = AmllCoverBridge.TrackInfo("track-a", "D:/music/a.flac", "Artist", "Artist", "Album")
        var nativeAttached = true
        val prepareCalls = AtomicInteger(0)

        val bridge = AmllCoverBridge(
            currentTrack = { track },
            settings = { MotionSettings(enabled = true) },
            savedCover = { null },
            prepare = { _, _ -> prepareCalls.incrementAndGet(); prepared },
            nativeCoverAttached = { nativeAttached },
            client = AmllCoverClient(server),
            mergedRoot = root.resolve("amll-cache"),
            log = PluginLog(null),
        )
        try {
            // Native playback page active and AMLL rebuilt page OFF -> no duplicate work.
            bridge.pollOnce()
            bridge.awaitIdle()
            assertEquals(0, prepareCalls.get())
            assertEquals(0, receiver.submissions.size)

            // AMLL rebuilt page turns ON (native cover detaches) -> bridge submits.
            rebuilt.activeFlag = true
            nativeAttached = false
            bridge.pollOnce()
            bridge.awaitIdle()
            assertEquals(1, prepareCalls.get())
            assertEquals(1, receiver.submissions.size)

            // AMLL OriginalPlayerPage stage: RebuiltPlayer.isActive() is false, native cover still unmounted -> keeps working.
            rebuilt.activeFlag = false
            bridge.pollOnce()
            bridge.awaitIdle()
            assertEquals(0, receiver.clears.size)

            // Turning rebuilt page back OFF so native cover reattaches clears AMLL submission.
            nativeAttached = true
            bridge.pollOnce()
            assertEquals(1, receiver.clears.size)
        } finally {
            bridge.close()
        }
    }

    @Test
    fun bridgeRetriesTemporaryRejectionAndHandlesTrackChange() {
        val server = MBeanServerFactory.newMBeanServer()
        val root = Files.createTempDirectory("amll-bridge-retry")
        val preparedA = prepareCachedSingleAsset(root.resolve("cache"), "333")
        val preparedB = prepareCachedSingleAsset(root.resolve("cache"), "444")
        val clock = AtomicLong(10_000L)
        val attempts = AtomicInteger(0)
        val receiver = FakeCoverReceiver(acceptSubmit = { attempts.incrementAndGet() >= 2 })
        server.registerMBean(StandardMBean(receiver, FakeCoverReceiverMBean::class.java, false), AmllCoverClient.COVER_RECEIVER_NAME)

        var track: AmllCoverBridge.TrackInfo? = AmllCoverBridge.TrackInfo("track-a", "D:/music/a.flac", "Artist", "Artist", "Album A")

        val bridge = AmllCoverBridge(
            currentTrack = { track },
            settings = { MotionSettings(enabled = true) },
            savedCover = { null },
            prepare = { album, _ -> if (album.album == "Album B") preparedB else preparedA },
            nativeCoverAttached = { false },
            client = AmllCoverClient(server),
            mergedRoot = root.resolve("amll-cache"),
            log = PluginLog(null),
            nowMs = clock::get,
        )
        try {
            bridge.pollOnce()
            bridge.awaitIdle()
            assertEquals(0, receiver.submissions.size)

            // Before quick retry backoff elapses, do not spin.
            clock.addAndGet(500L)
            bridge.pollOnce()
            bridge.awaitIdle()
            assertEquals(0, receiver.submissions.size)

            // After quick retry backoff elapses, retry succeeds.
            clock.addAndGet(1_500L)
            bridge.pollOnce()
            bridge.awaitIdle()
            assertEquals(1, receiver.submissions.size)
            assertEquals("track-a", receiver.submissions[0].trackId)

            // Switching track submits the new track without clearing the old one.
            track = AmllCoverBridge.TrackInfo("track-b", "D:/music/b.flac", "Artist", "Artist", "Album B")
            bridge.pollOnce()
            bridge.awaitIdle()
            assertEquals(2, receiver.submissions.size)
            assertEquals("track-b", receiver.submissions[1].trackId)
            assertEquals(0, receiver.clears.size)

            // Track with neither id nor path is safely ignored.
            track = AmllCoverBridge.TrackInfo("", "", "Artist", "Artist", "Album C")
            bridge.pollOnce()
            bridge.awaitIdle()
            assertEquals(2, receiver.submissions.size)
        } finally {
            bridge.close()
        }
    }
}
