package dev.saltmotion.interop

import dev.saltmotion.artwork.PreparedMotion
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.UUID

/** Resolves a verified local cache entry into a single MP4 file accepted by AMLL into SPW. */
internal object AmllCoverVideo {
    private const val MAX_MERGED_BYTES = 268_435_456L
    private val ASSET_NAME = Regex("asset-[0-9]{3}\\.mp4")
    private val MAP_URI = Regex("URI=\"([^\"]+)\"")
    private val MAP_RANGE = Regex("BYTERANGE=\"([0-9]+)(?:@([0-9]+))?\"")
    private val SEG_RANGE = Regex("^#EXT-X-BYTERANGE:([0-9]+)(?:@([0-9]+))?$")

    private data class Slice(val file: Path, val offset: Long, val length: Long)

    fun resolve(prepared: PreparedMotion, mergedRoot: Path? = null): Path? {
        if (!prepared.cached) return null
        val playlist = runCatching { Path.of(prepared.stream.url).toAbsolutePath().normalize() }.getOrNull() ?: return null
        val directory = playlist.parent ?: return null
        if (!isSafeRegularFile(playlist) || Files.isSymbolicLink(directory)) return null
        val playlistBytes = runCatching { Files.readAllBytes(playlist) }.getOrNull() ?: return null
        val text = playlistBytes.toString(Charsets.UTF_8)
        val slices = parseSlices(directory, text) ?: return null
        if (slices.isEmpty()) return null
        val files = slices.map { it.file }.distinct()
        if (files.size == 1) {
            return files.single()
        }
        val targetRoot = mergedRoot?.toAbsolutePath()?.normalize() ?: return null
        return assembleMerged(prepared.motion.albumId, playlistBytes, slices, targetRoot)
    }

    private fun parseSlices(directory: Path, text: String): List<Slice>? {
        val slices = mutableListOf<Slice>()
        val lastEndByFile = mutableMapOf<Path, Long>()
        var pendingRange: Pair<Long, Long?>? = null
        for (raw in text.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            if (line.startsWith("#EXT-X-MAP:")) {
                val name = MAP_URI.find(line)?.groupValues?.get(1) ?: return null
                val file = verifiedAsset(directory, name) ?: return null
                val rangeMatch = MAP_RANGE.find(line)
                val slice = if (rangeMatch != null) {
                    val length = rangeMatch.groupValues[1].toLongOrNull() ?: return null
                    val offset = rangeMatch.groupValues[2].takeIf(String::isNotEmpty)?.toLongOrNull() ?: 0L
                    boundedSlice(file, offset, length) ?: return null
                } else {
                    val size = runCatching { Files.size(file) }.getOrNull() ?: return null
                    if (size <= 0L) return null
                    Slice(file, 0L, size)
                }
                slices += slice
                lastEndByFile[file] = slice.offset + slice.length
                continue
            }
            if (line.startsWith("#EXT-X-BYTERANGE:")) {
                val match = SEG_RANGE.matchEntire(line) ?: return null
                val length = match.groupValues[1].toLongOrNull() ?: return null
                val offset = match.groupValues[2].takeIf(String::isNotEmpty)?.toLongOrNull()
                pendingRange = length to offset
                continue
            }
            if (line.startsWith('#')) continue
            val file = verifiedAsset(directory, line) ?: return null
            val range = pendingRange
            pendingRange = null
            val slice = if (range != null) {
                val offset = range.second ?: lastEndByFile[file] ?: 0L
                boundedSlice(file, offset, range.first) ?: return null
            } else {
                val size = runCatching { Files.size(file) }.getOrNull() ?: return null
                if (size <= 0L) return null
                Slice(file, 0L, size)
            }
            slices += slice
            lastEndByFile[file] = slice.offset + slice.length
        }
        return slices
    }

    private fun verifiedAsset(directory: Path, name: String): Path? {
        if (!ASSET_NAME.matches(name)) return null
        val candidate = directory.resolve(name).normalize()
        if (candidate.parent != directory || !isSafeRegularFile(candidate)) return null
        return candidate
    }

    private fun boundedSlice(file: Path, offset: Long, length: Long): Slice? {
        if (offset < 0L || length <= 0L) return null
        val size = runCatching { Files.size(file) }.getOrNull() ?: return null
        if (offset > size || length > size - offset) return null
        return Slice(file, offset, length)
    }

    private fun isSafeRegularFile(path: Path): Boolean =
        Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) && !Files.isSymbolicLink(path)

    private fun assembleMerged(albumId: String, playlistBytes: ByteArray, slices: List<Slice>, root: Path): Path? {
        if (!albumId.matches(Regex("[1-9][0-9]{0,19}"))) return null
        var total = 0L
        for (slice in slices) {
            if (slice.length > MAX_MERGED_BYTES - total) return null
            total += slice.length
        }
        if (total <= 0L) return null
        Files.createDirectories(root)
        if (Files.isSymbolicLink(root)) return null
        val digest = MessageDigest.getInstance("SHA-256").digest(playlistBytes)
            .take(8).joinToString("") { "%02x".format(it) }
        val destination = root.resolve("$albumId-$digest.mp4")
        if (isSafeRegularFile(destination) && runCatching { Files.size(destination) }.getOrNull() == total) {
            return destination
        }
        val temporary = root.resolve(".amll-${UUID.randomUUID()}.tmp")
        try {
            Files.newOutputStream(temporary, StandardOpenOption.CREATE_NEW).use { output ->
                val buffer = ByteArray(65_536)
                for (slice in slices) {
                    RandomAccessFile(slice.file.toFile(), "r").use { input ->
                        input.seek(slice.offset)
                        var remaining = slice.length
                        while (remaining > 0L) {
                            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                            if (read <= 0) return null
                            output.write(buffer, 0, read)
                            remaining -= read
                        }
                    }
                }
            }
            Files.move(temporary, destination, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            return destination
        } catch (_: Exception) {
            return null
        } finally {
            runCatching { Files.deleteIfExists(temporary) }
        }
    }
}
