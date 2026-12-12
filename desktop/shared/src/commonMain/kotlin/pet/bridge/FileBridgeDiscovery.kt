package pet.bridge

import kotlinx.serialization.decodeFromString
import pet.protocol.BridgeInfo
import pet.protocol.petJson

internal class FileBridgeDiscovery(
    private val path: String = defaultBridgeFilePath(),
) : BridgeDiscovery {
    override fun read(): BridgeInfo? {
        val text = readTextFile(path) ?: return null
        val info = runCatching { petJson.decodeFromString<BridgeInfo>(text) }.getOrNull() ?: return null
        if (info.version != 1) return null
        if (info.host.isBlank()) return null
        if (info.port !in 1..65535) return null
        if (info.token.isBlank()) return null
        return info
    }
}
