package wakelamp.bridge

import wakelamp.protocol.BridgeInfo
import wakelamp.protocol.CommandWire
import wakelamp.protocol.StateWire

internal data class ClientInfo(
    val clientId: String,
    val appVersion: String,
    val platform: String,
    val pid: Int? = null,
)

internal interface BridgeDiscovery {
    fun read(): BridgeInfo?
}

internal class BridgeUnauthorized(message: String) : Exception(message)

internal class BridgeProtocolException(message: String) : Exception(message)

internal data class ClientSettings(
    val layout: String,
    val size: String,
    val sizePx: Int,
    val showFrame: Boolean,
    val glassOpacity: Float,
    val queueVisibility: String,
    val queuePlacement: String,
    val showIndex: Boolean,
    val showTaskTitle: Boolean,
    val blinkRunning: Boolean,
    val blinkAttention: Boolean,
    val blinkCompleted: Boolean,
)

internal interface WakeLampBridge {
    suspend fun hello(info: BridgeInfo, client: ClientInfo): List<CommandWire>
    suspend fun state(info: BridgeInfo, clientId: String, settings: ClientSettings): StateWire
    suspend fun goodbye(info: BridgeInfo, clientId: String)
    suspend fun acknowledge(info: BridgeInfo, clientId: String, commandId: String)
    fun close()
}
