package wakelamp.bridge

import io.ktor.client.HttpClient

internal expect fun defaultBridgeFilePath(): String

internal expect fun readTextFile(path: String): String?

internal expect fun createDesktopHttpClient(): HttpClient

internal expect fun platformName(): String

internal expect fun appVersion(): String

internal expect fun currentProcessId(): Int?

internal fun newClientId(): String {
    val suffix = buildString {
        repeat(8) {
            append(kotlin.random.Random.nextInt(0, 16).toString(16))
        }
    }
    return "dsh-wakelamp-$suffix"
}
