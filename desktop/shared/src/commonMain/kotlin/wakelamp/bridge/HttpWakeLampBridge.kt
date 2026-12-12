package wakelamp.bridge

import io.ktor.client.HttpClient
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import wakelamp.protocol.AckRequest
import wakelamp.protocol.BridgeInfo
import wakelamp.protocol.CommandWire
import wakelamp.protocol.GoodbyeRequest
import wakelamp.protocol.HelloRequest
import wakelamp.protocol.HelloResponse
import wakelamp.protocol.StateWire
import wakelamp.protocol.wakelampJson

internal class HttpWakeLampBridge(
    private val client: HttpClient,
) : WakeLampBridge {
    override suspend fun hello(info: BridgeInfo, client: ClientInfo): List<CommandWire> {
        val response = postJson(
            info = info,
            path = "/v1/hello",
            body = wakelampJson.encodeToString(
                HelloRequest(
                    protocol = 1,
                    clientId = client.clientId,
                    appVersion = client.appVersion,
                    platform = client.platform,
                    pid = client.pid,
                ),
            ),
        )
        ensureAuthorized(response.status)
        if (!response.status.isSuccess()) {
            throw BridgeProtocolException("hello failed with HTTP ${response.status.value}")
        }
        return wakelampJson.decodeFromString<HelloResponse>(response.bodyAsText()).commands
    }

    override suspend fun state(info: BridgeInfo, clientId: String, settings: ClientSettings): StateWire {
        val response = client.get("${base(info)}/v1/state") {
            header(HttpHeaders.Authorization, "Bearer ${info.token}")
            header("X-DSH-Wakelamp-Client", clientId)
            parameter("layout", settings.layout)
            parameter("size", settings.size)
            parameter("sizePx", settings.sizePx)
            parameter("frame", if (settings.showFrame) 1 else 0)
            parameter("queue", settings.queueVisibility)
            parameter("placement", settings.queuePlacement)
            parameter("glass", settings.glassOpacity)
            parameter("showIndex", if (settings.showIndex) 1 else 0)
            parameter("title", if (settings.showTaskTitle) 1 else 0)
            parameter("blinkRunning", if (settings.blinkRunning) 1 else 0)
            parameter("blinkAttention", if (settings.blinkAttention) 1 else 0)
            parameter("blinkCompleted", if (settings.blinkCompleted) 1 else 0)
        }
        ensureAuthorized(response.status)
        if (!response.status.isSuccess()) {
            throw BridgeProtocolException("state failed with HTTP ${response.status.value}")
        }
        return wakelampJson.decodeFromString<StateWire>(response.bodyAsText())
    }

    override suspend fun goodbye(info: BridgeInfo, clientId: String) {
        runCatching {
            postJson(
                info = info,
                path = "/v1/goodbye",
                body = wakelampJson.encodeToString(GoodbyeRequest(clientId = clientId)),
            )
        }
    }

    override suspend fun acknowledge(info: BridgeInfo, clientId: String, commandId: String) {
        runCatching {
            postJson(
                info = info,
                path = "/v1/commands/ack",
                body = wakelampJson.encodeToString(AckRequest(clientId = clientId, commandId = commandId)),
            )
        }
    }

    override fun close() {
        client.close()
    }

    private suspend fun postJson(info: BridgeInfo, path: String, body: String): HttpResponse {
        val builder = HttpRequestBuilder()
        builder.url("${base(info)}$path")
        builder.method = HttpMethod.Post
        builder.header(HttpHeaders.Authorization, "Bearer ${info.token}")
        builder.contentType(ContentType.Application.Json)
        builder.setBody(body)
        return client.request(builder)
    }

    private fun base(info: BridgeInfo): String = "http://${info.host}:${info.port}"

    private fun ensureAuthorized(status: HttpStatusCode) {
        if (status == HttpStatusCode.Unauthorized) {
            throw BridgeUnauthorized("bridge rejected the client token")
        }
    }
}
