package wakelamp.windows

import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.nio.file.StandardOpenOption

/** Prevents duplicate overlay processes when the plugin and a manual launch race. */
internal class SingleInstance private constructor(
    private val channel: FileChannel,
    private val lock: FileLock,
) {
    fun release() {
        runCatching { lock.release() }
        runCatching { channel.close() }
    }

    companion object {
        fun tryLock(): SingleInstance? {
            return try {
                val path = lockPath()
                Files.createDirectories(path.parent)
                val channel = FileChannel.open(
                    path,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE,
                )
                val lock = channel.tryLock() ?: run {
                    channel.close()
                    return null
                }
                SingleInstance(channel, lock)
            } catch (error: Throwable) {
                System.err.println("[dsh-wakelamp] single-instance lock failed: $error")
                null
            }
        }

        private fun lockPath(): Path {
            val override = System.getenv("DSH_WAKELAMP_STATE_DIR")
            val base = if (!override.isNullOrBlank()) {
                Paths.get(override)
            } else {
                Paths.get(System.getProperty("user.home"), ".dsh", "dsh-wakelamp")
            }
            return base.resolve("desktop").resolve("instance.lock")
        }
    }
}
