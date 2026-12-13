package wakelamp.windows

import java.awt.GraphicsEnvironment
import java.awt.Point
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

internal class BadgePositionStore {
    private val file: Path = run {
        val override = System.getenv("DSH_WAKELAMP_STATE_DIR")
        val base = if (!override.isNullOrBlank()) {
            Paths.get(override)
        } else {
            Paths.get(System.getProperty("user.home"), ".dsh", "dsh-wakelamp")
        }
        base.resolve("desktop").resolve("badge-position.txt")
    }

    fun exists(): Boolean = runCatching { Files.isRegularFile(file) }.getOrDefault(false)

    fun load(): Point {
        val bounds = GraphicsEnvironment.getLocalGraphicsEnvironment().maximumWindowBounds
        val fallbackX = bounds.x + bounds.width - 84
        val fallbackY = bounds.y + bounds.height - 100
        val values = runCatching {
            Files.readString(file).trim().split(',').map { it.trim().toInt() }
        }.getOrNull()
        val x = values?.getOrNull(0) ?: fallbackX
        val y = values?.getOrNull(1) ?: fallbackY
        return Point(
            x.coerceIn(bounds.x, bounds.x + bounds.width - 64),
            y.coerceIn(bounds.y, bounds.y + bounds.height - 60),
        )
    }

    fun save(point: Point) {
        runCatching {
            Files.createDirectories(file.parent)
            Files.writeString(file, "${point.x},${point.y}\n")
        }
    }
}
