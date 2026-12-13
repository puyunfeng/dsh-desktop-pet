package wakelamp.bridge

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.HttpTimeout
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.readBytes
import kotlinx.cinterop.toKString
import platform.Foundation.NSBundle
import platform.Foundation.NSHomeDirectory
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.getenv

@OptIn(ExperimentalForeignApi::class)
internal actual fun defaultBridgeFilePath(): String {
    val override = getenv("DSH_WAKELAMP_BRIDGE_FILE")?.toKString()
    if (!override.isNullOrBlank()) return override
    val dshHome = getenv("DSH_HOME")?.toKString()?.takeIf { it.isNotBlank() } ?: "${NSHomeDirectory()}/.dsh"
    return "$dshHome/dsh-wakelamp/bridge.json"
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun readTextFile(path: String): String? = memScoped {
    val file = fopen(path, "r") ?: return@memScoped null
    try {
        val content = StringBuilder()
        val buffer = allocArray<ByteVar>(65_536)
        while (true) {
            val read = fread(buffer, 1uL, 65_536uL, file).toInt()
            if (read <= 0) break
            content.append(buffer.readBytes(read).decodeToString())
            if (content.length > 1_000_000) return@memScoped null
        }
        content.toString()
    } finally {
        fclose(file)
    }
}

internal actual fun createDesktopHttpClient(): HttpClient = HttpClient(Darwin) {
    expectSuccess = false
    install(HttpTimeout) {
        requestTimeoutMillis = 1_500
        connectTimeoutMillis = 1_000
        socketTimeoutMillis = 1_500
    }
}

internal actual fun platformName(): String = "macos"

internal actual fun appVersion(): String {
    val version = NSBundle.mainBundle.objectForInfoDictionaryKey("CFBundleShortVersionString") as? String
    return version ?: "1.3.4"
}

@OptIn(ExperimentalForeignApi::class)
internal actual fun currentProcessId(): Int? = platform.posix.getpid()
