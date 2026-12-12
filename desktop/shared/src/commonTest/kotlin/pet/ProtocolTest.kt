package pet

import kotlinx.serialization.decodeFromString
import pet.protocol.BridgeInfo
import pet.protocol.StateWire
import pet.protocol.petJson
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ProtocolTest {
    @Test
    fun decodesStateWithUnknownFieldsAndTasks() {
        val json = """
            {
              "protocol": 1,
              "seq": 9,
              "generatedAt": 100,
              "runningCount": 2,
              "attentionCount": 1,
              "completion": { "at": 50, "remainingMs": 1200, "future": true },
              "commands": [{ "id": "c1", "type": "reconnect", "extra": 1 }],
              "tasks": [
                { "id": "a", "state": "running", "remainingMs": 0, "future": true },
                { "id": "b", "state": "attention" },
                { "id": "c", "state": "completed", "remainingMs": 500 }
              ],
              "unknown": "ignored"
            }
        """.trimIndent()
        val state = petJson.decodeFromString<StateWire>(json)
        assertEquals(1, state.protocol)
        assertEquals(2, state.runningCount)
        assertEquals(1, state.attentionCount)
        assertEquals(1200, state.completion?.remainingMs)
        assertEquals(3, state.tasks.size)
        assertEquals("attention", state.tasks[1].state)
        assertEquals(500, state.tasks[2].remainingMs)
        assertEquals("reconnect", state.commands.single().type)
    }

    @Test
    fun missingTasksMeansLegacySnapshot() {
        val state = petJson.decodeFromString<StateWire>("""{"protocol":1,"runningCount":1}""")
        assertNull(state.completion)
        assertEquals(0, state.attentionCount)
        assertEquals(0, state.tasks.size)
    }

    @Test
    fun decodesDiscoveryFile() {
        val info = petJson.decodeFromString<BridgeInfo>(
            """{"version":1,"host":"127.0.0.1","port":47821,"token":"abc","pid":7,"updatedAt":10}""",
        )
        assertEquals(47821, info.port)
        assertEquals("abc", info.token)
    }
}
