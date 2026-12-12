package wakelamp.protocol

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Wire models shared by the loopback bridge. Unknown fields are ignored for forward compatibility. */
@Serializable
internal data class BridgeInfo(
    val version: Int = 0,
    val host: String = "127.0.0.1",
    val port: Int = 0,
    val token: String = "",
    val pid: Int? = null,
    val updatedAt: Long? = null,
)

@Serializable
internal data class CompletionWire(
    val at: Long = 0,
    val remainingMs: Long = 0,
)

@Serializable
internal data class CommandWire(
    val id: String = "",
    val type: String = "",
    val value: String? = null,
    val showFrame: Boolean? = null,
    val showQueue: Boolean? = null,
    val showBadge: Boolean? = null,
    val showIndex: Boolean? = null,
    val showTitle: Boolean? = null,
    val blinkRunning: Boolean? = null,
    val blinkAttention: Boolean? = null,
    val blinkCompleted: Boolean? = null,
)

@Serializable
internal data class TaskWire(
    val id: String = "",
    val title: String = "",
    val state: String = "",
    val remainingMs: Long = 0,
)

@Serializable
internal data class StateWire(
    val protocol: Int = 0,
    val seq: Long = 0,
    val generatedAt: Long = 0,
    val runningCount: Int = 0,
    val attentionCount: Int = 0,
    val completion: CompletionWire? = null,
    val commands: List<CommandWire> = emptyList(),
    val tasks: List<TaskWire> = emptyList(),
)

@Serializable
internal data class HelloRequest(
    val protocol: Int,
    val clientId: String,
    val appVersion: String,
    val platform: String,
    val pid: Int? = null,
)

@Serializable
internal data class HelloResponse(
    val protocol: Int = 0,
    val serverTime: Long = 0,
    val completionHoldMs: Long = 10_000,
    val commands: List<CommandWire> = emptyList(),
)

@Serializable
internal data class GoodbyeRequest(
    val clientId: String,
    val reason: String = "quit",
)

@Serializable
internal data class AckRequest(
    val clientId: String,
    val commandId: String,
)

internal val wakelampJson: Json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}
