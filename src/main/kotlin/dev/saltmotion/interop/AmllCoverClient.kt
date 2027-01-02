package dev.saltmotion.interop

import java.lang.management.ManagementFactory
import java.nio.file.Path
import javax.management.MBeanServer
import javax.management.ObjectName

/** Pure-JDK JMX client for AMLL into SPW's Protocol 1 CoverReceiver and RebuiltPlayer MBeans. */
internal class AmllCoverClient(
    private val server: MBeanServer = ManagementFactory.getPlatformMBeanServer(),
    private val providerId: String = PROVIDER_ID,
) {
    fun isReceiverActive(): Boolean = runCatching {
        if (!server.isRegistered(COVER_RECEIVER_NAME)) return false
        val version = server.getAttribute(COVER_RECEIVER_NAME, "ProtocolVersion") as? Number ?: return false
        if (version.toInt() != PROTOCOL_VERSION) return false
        server.getAttribute(COVER_RECEIVER_NAME, "Active") == true
    }.getOrDefault(false)

    fun isRebuiltPlayerActive(): Boolean? = runCatching {
        if (!server.isRegistered(REBUILT_PLAYER_NAME)) return null
        server.getAttribute(REBUILT_PLAYER_NAME, "Active") as? Boolean
    }.getOrNull()

    fun submitCover(trackId: String, audioPath: String, videoPath: Path, mode: String = MODE_SLEEVE): Boolean = runCatching {
        if (!isReceiverActive()) return false
        val absoluteVideo = videoPath.toAbsolutePath().normalize().toString()
        if (supportsModeOperation()) {
            server.invoke(
                COVER_RECEIVER_NAME,
                OP_SUBMIT_WITH_MODE,
                arrayOf<Any>(providerId, trackId, audioPath, absoluteVideo, mode),
                SUBMIT_WITH_MODE_SIG,
            ) == true
        } else {
            server.invoke(
                COVER_RECEIVER_NAME,
                OP_SUBMIT,
                arrayOf<Any>(providerId, trackId, audioPath, absoluteVideo),
                SUBMIT_SIG,
            ) == true
        }
    }.getOrDefault(false)

    fun clearCover(trackId: String, audioPath: String): Boolean = runCatching {
        if (!isReceiverActive()) return false
        server.invoke(
            COVER_RECEIVER_NAME,
            OP_CLEAR,
            arrayOf<Any>(providerId, trackId, audioPath),
            CLEAR_SIG,
        ) == true
    }.getOrDefault(false)

    private fun supportsModeOperation(): Boolean {
        val info = server.getMBeanInfo(COVER_RECEIVER_NAME)
        return info.operations.any { op ->
            op.name == OP_SUBMIT_WITH_MODE && op.signature.size == SUBMIT_WITH_MODE_SIG.size &&
                op.signature.indices.all { op.signature[it].type == SUBMIT_WITH_MODE_SIG[it] }
        }
    }

    companion object {
        const val PROTOCOL_VERSION = 1
        const val PROVIDER_ID = "dev.saltmotion"
        const val MODE_SLEEVE = "sleeve"
        const val MODE_REPLACE = "replace"
        val COVER_RECEIVER_NAME = ObjectName("io.github.gaboron.amllspw:type=CoverReceiver,version=1")
        val REBUILT_PLAYER_NAME = ObjectName("io.github.gaboron.amllspw:type=RebuiltPlayer,version=2")
        private const val OP_SUBMIT = "submitCover"
        private const val OP_SUBMIT_WITH_MODE = "submitCoverWithMode"
        private const val OP_CLEAR = "clearCover"
        private val SUBMIT_SIG = arrayOf(
            String::class.java.name,
            String::class.java.name,
            String::class.java.name,
            String::class.java.name,
        )
        private val SUBMIT_WITH_MODE_SIG = arrayOf(
            String::class.java.name,
            String::class.java.name,
            String::class.java.name,
            String::class.java.name,
            String::class.java.name,
        )
        private val CLEAR_SIG = arrayOf(
            String::class.java.name,
            String::class.java.name,
            String::class.java.name,
        )
    }
}
