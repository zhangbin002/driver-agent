package io.github.zhangbin002.driveragent.protocol.openai

import io.github.zhangbin002.driveragent.domain.chat.ChatMessage
import io.github.zhangbin002.driveragent.domain.chat.ChatRole
import io.github.zhangbin002.driveragent.domain.chat.ToolCall
import io.github.zhangbin002.driveragent.domain.chat.ToolDefinition
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class OpenAiCodecTest {
    @Test
    fun `request encodes mixed roles, linked tool results and a schema object`() {
        val call = ToolCall("call_1", "status", """{"zone":"front"}""")
        val messages = listOf(
            ChatMessage(ChatRole.SYSTEM, "System prompt"),
            ChatMessage(ChatRole.USER, "查看状态"),
            ChatMessage(ChatRole.ASSISTANT, "", toolCalls = listOf(call)),
            ChatMessage(ChatRole.TOOL, "ready", toolCallId = call.id),
        )
        val tools = listOf(ToolDefinition("status", "Get status", """{"type":"object"}"""))
        val expected = """
            {
              "model":"fixture-model", "stream":true, "max_tokens":48,
              "messages":[
                {"role":"system", "content":"System prompt"},
                {"role":"user", "content":"查看状态"},
                {"role":"assistant", "content":null, "tool_calls":[
                  {"id":"call_1", "type":"function", "function":{"name":"status", "arguments":"{\"zone\":\"front\"}"}}
                ]},
                {"role":"tool", "content":"ready", "tool_call_id":"call_1"}
              ],
              "tools":[{"type":"function", "function":{
                "name":"status", "description":"Get status", "parameters":{"type":"object"}
              }}]
            }
        """.trimIndent()
        val actual = OpenAiCodec.encodeRequest("fixture-model", messages, tools, 48)
        assertEquals(Json.parseToJsonElement(expected), Json.parseToJsonElement(actual))
    }

    @Test
    fun `official OpenAI reasoning models use the completion token field`() {
        val messages = listOf(ChatMessage(ChatRole.USER, "Reply briefly"))
        val cases = listOf(
            Triple("api.openai.com", "o3-mini", "max_completion_tokens"),
            Triple("api.openai.com", "o4-mini-2025-04-16", "max_completion_tokens"),
            Triple("api.openai.com", "gpt-4o-mini", "max_tokens"),
            Triple("compatible.example.test", "o1", "max_tokens"),
        )
        for ((host, model, expectedField) in cases) {
            val request = parseObject(
                OpenAiCodec.encodeRequest(model, messages, maxOutputTokens = 48, endpointHost = host),
            )
            val tokenFields = request.keySet().intersect(setOf("max_tokens", "max_completion_tokens"))
            assertEquals(setOf(expectedField), tokenFields)
            assertEquals(48, request.get(expectedField).asInt)
        }
    }

    @Test
    fun `SSE dispatches text from multiline data and accepts comments and usage`() {
        val events = decode(
            """
                : keep-alive
                id: 1
                event: message
                data: {"choices":[{"index":0,
                data: "delta":{"content":"您好"},"finish_reason":null}]}

                data: {"choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}

                data: {"choices":[],"usage":{"total_tokens":10}}

                data: [DONE]

            """.trimIndent(),
        )
        assertEquals(listOf(OpenAiStreamEvent.TextDelta("您好"), OpenAiStreamEvent.Done(emptyList())), events)
    }

    @Test
    fun `interleaved tool calls assemble all fragments and preserve index order`() {
        val events = decode(
            """
                data: {"choices":[{"index":0,"delta":{"tool_calls":[
                data: {"index":1,"id":"call_","type":"function","function":{"name":"rea","arguments":"{\"x\":"}},
                data: {"index":0,"id":"call_0","type":"function","function":{"name":"status","arguments":"{}"}}
                data: ]}}]}

                data: {"choices":[{"index":0,"delta":{"tool_calls":[
                data: {"index":1,"id":"1","function":{"name":"d","arguments":"1}"}}
                data: ]},"finish_reason":"tool_calls"}]}

                data: [DONE]

            """.trimIndent(),
        )
        val calls = listOf(ToolCall("call_0", "status", "{}"), ToolCall("call_1", "read", """{"x":1}"""))
        assertEquals(listOf(OpenAiStreamEvent.Done(calls)), events)
    }

    @Test
    fun `malformed SSE data and unterminated streams fail`() {
        assertThrows(OpenAiProtocolException::class.java) { decode("data: {invalid}\n") }
        assertThrows(OpenAiProtocolException::class.java) { decode(FINISH_CHUNK) }
        assertThrows(OpenAiProtocolException::class.java) { decode("$FINISH_CHUNK\ndata: [DONE]") }
        assertThrows(OpenAiProtocolException::class.java) { decode("data: [DONE]\n") }
    }

    @Test
    fun `invalid or incomplete tools fail before emitting calls`() {
        val fragments = listOf(
            """{"index":0,"id":"call_0","function":{"name":"read","arguments":"{"}}""",
            """{"index":0,"id":"call_0","function":{"name":"read","arguments":"{\"x\":NaN}"}}""",
            """{"index":0,"function":{"name":"read","arguments":"{}"}}""",
            """{"index":1,"id":"call_1","function":{"name":"read","arguments":"{}"}}""",
        )
        for (fragment in fragments) {
            assertThrows(OpenAiProtocolException::class.java) {
                decode(
                    """data: {"choices":[{"index":0,"delta":{"tool_calls":[$fragment]},""" +
                        """"finish_reason":"tool_calls"}]}""" + "\n\ndata: [DONE]\n",
                )
            }
        }
    }

    @Test
    fun `excessive JSON nesting is reported as a protocol error`() {
        val nested = "[".repeat(1024) + "0" + "]".repeat(1024)
        assertThrows(OpenAiProtocolException::class.java) { decode("data: {\"choices\":$nested}\n") }
    }

    @Test
    fun `errors in JSON or the event stream expose typed classifications`() {
        val contextLimit = """{"error":{"code":"context_length_exceeded","message":"Server detail"}}"""
        val authentication = """{"error":{"type":"authentication_error"}}"""
        assertEquals(OpenAiErrorKind.CONTEXT_LIMIT, OpenAiCodec.decodeError(contextLimit))
        assertEquals(OpenAiErrorKind.API, OpenAiCodec.decodeError("not JSON"))
        assertEquals(
            listOf(OpenAiStreamEvent.Error(OpenAiErrorKind.AUTHENTICATION)),
            decode("data: $authentication\n"),
        )
    }

    private fun decode(sse: String): List<OpenAiStreamEvent> {
        val decoder = OpenAiCodec.newStream()
        val events = sse.lines().mapNotNull(decoder::acceptLine)
        decoder.endOfInput()
        return events
    }

    private companion object {
        const val FINISH_CHUNK = """data: {"choices":[{"index":0,"delta":{},"finish_reason":"stop"}]}""" + "\n"
    }
}
