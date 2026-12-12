package wakelamp.bridge

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout

internal actual fun defaultBridgeFilePath(): String {
    val override = System.getenv("DSH_WAKELAMP_BRIDGE_FILE")
    if (!override.isNullOrBlank()) return override
    val dshHome = System.getenv("DSH_HOME")?.takeIf { it.isNotBlank() }
        ?: (System.getProperty("user.home") + "/.dsh")
    return "$dshHome/dsh-wakelamp/bridge.json"
}

internal actual fun readTextFile(path: String): String? {
    return try {
        val file = java.io.File(path)
        if (file.isFile) file.readText() else null
    } catch (_: Exception) {
        null
    }
}

internal actual fun createDesktopHttpClient(): HttpClient = HttpClient(CIO) {
    expectSuccess = false
    install(HttpTimeout) {
        requestTimeoutMillis = 1_500
        connectTimeoutMillis = 1_000
        socketTimeoutMillis = 1_500
    }
}

internal actual fun platformName(): String {
    val os = System.getProperty("os.name").lowercase()
    return when {
        os.contains("win") -> "windows"
        os.contains("mac") -> "macos"
        else -> "jvm"
    }
}

internal actual fun appVersion(): String = System.getenv("DSH_WAKELAMP_APP_VERSION") ?: "1.3.3"

internal actual fun currentProcessId(): Int? = ProcessHandle.current().pid().toInt()
