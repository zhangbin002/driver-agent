package io.github.zhangbin002.driveragent.adapter.cloud

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import io.github.zhangbin002.driveragent.domain.chat.ChatMessage
import io.github.zhangbin002.driveragent.domain.chat.ChatRole
import io.github.zhangbin002.driveragent.domain.chat.ModelProfile
import io.github.zhangbin002.driveragent.ports.model.ModelErrorKind
import io.github.zhangbin002.driveragent.ports.model.ModelEvent
import io.github.zhangbin002.driveragent.ports.model.ModelException
import java.net.InetSocketAddress
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenAiChatModelTest {
    private val model = OpenAiChatModel(allowLoopbackHttp = true)
    private val messages = listOf(ChatMessage(ChatRole.USER, "你好"))

    @Test
    fun `posts JSON to the configured path and reads UTF-8 SSE`() {
        val captured = AtomicReference<CapturedRequest>()
        withServer { exchange ->
            captured.set(CapturedRequest.from(exchange))
            exchange.respond(
                200,
                "text/event-stream",
                """data: {"choices":[{"index":0,"delta":{"content":"您好"},"finish_reason":"stop"}]}""" +
                    "\r\n\r\ndata: [DONE]\r\n\r\n",
            )
        }.use { fixture ->
            assertEquals(
                listOf(ModelEvent.TextDelta("您好"), ModelEvent.Completed),
                runBlocking { model.stream(fixture.profile, FIXTURE_KEY, messages).toList() },
            )
        }
        val request = captured.get()
        assertEquals("POST", request.method)
        assertEquals("/compat/v1/chat/completions", request.path)
        assertEquals("Bearer $FIXTURE_KEY", request.authorization)
        assertEquals("text/event-stream", request.accept)
        assertTrue(request.contentType.startsWith("application/json"))
        val expected = """{"model":"fixture-model","stream":true,"messages":[{"role":"user","content":"你好"}]}"""
        assertEquals(expected, request.body)
    }

    @Test
    fun `stopping collection cancels a response blocked waiting for another event`() {
        val releaseServer = CountDownLatch(1)
        withServer { exchange ->
            exchange.responseHeaders.set("Content-Type", "text/event-stream")
            exchange.sendResponseHeaders(200, 0)
            val firstEvent = """data: {"choices":[{"index":0,"delta":{"content":"first"}}]}""" + "\r\r"
            exchange.responseBody.write(firstEvent.toByteArray())
            exchange.responseBody.flush()
            releaseServer.await(10, TimeUnit.SECONDS)
        }.use { fixture ->
            try {
                val first = runBlocking {
                    withTimeout(3_000) { model.stream(fixture.profile, FIXTURE_KEY, messages).first() }
                }
                assertEquals(ModelEvent.TextDelta("first"), first)
            } finally {
                releaseServer.countDown()
            }
        }
    }

    @Test
    fun `context and authentication errors redact echoed authorization and response details`() {
        val cases = listOf(400 to ModelErrorKind.CONTEXT_LIMIT, 401 to ModelErrorKind.AUTHENTICATION)
        for ((status, kind) in cases) {
            withServer { exchange ->
                val detail = exchange.requestHeaders.getFirst("Authorization")
                val body = """{"error":{"code":"context_length_exceeded","message":"$detail"}}"""
                exchange.respond(status, "application/json", body)
            }.use { fixture ->
                val failure = assertFailure(fixture.profile, kind)
                assertEquals(status, failure.statusCode)
                assertFalse(failure.toString().contains(FIXTURE_KEY))
                assertNull(failure.cause)
            }
        }
    }

    @Test
    fun `HTTP redirects are reported and never followed`() {
        withServer { exchange ->
            exchange.responseHeaders.set("Location", "/redirected")
            exchange.respond(307, "application/json", "{}")
        }.use { fixture ->
            val failure = assertFailure(fixture.profile, ModelErrorKind.HTTP)
            assertEquals(307, failure.statusCode)
        }
    }

    @Test
    fun `a streaming context error reaches the caller`() {
        withServer { exchange ->
            exchange.respond(
                200,
                "text/event-stream",
                """data: {"error":{"message":"This model's maximum context length is 2048 tokens"}}""" + "\n\n",
            )
        }.use { fixture ->
            assertFailure(fixture.profile, ModelErrorKind.CONTEXT_LIMIT)
        }
    }

    @Test
    fun `truncated success and invalid tool arguments do not emit tool calls or completion`() {
        val fragment = """{"index":0,"id":"call_0","function":{"name":"read","arguments":"{"}}"""
        val invalidCall = """data: {"choices":[{"index":0,"delta":{"tool_calls":[$fragment]},""" +
            """"finish_reason":"tool_calls"}]}"""
        val cases = listOf("$invalidCall\n\ndata: [DONE]\n\n", "$invalidCall\n\n")
        for (sse in cases) {
            withServer { it.respond(200, "text/event-stream", sse) }.use { fixture ->
                val events = mutableListOf<ModelEvent>()
                val failure = assertThrows(ModelException::class.java) {
                    runBlocking { model.stream(fixture.profile, FIXTURE_KEY, messages).toList(events) }
                }
                assertEquals(ModelErrorKind.PROTOCOL, failure.kind)
                assertEquals(emptyList<ModelEvent>(), events)
            }
        }
    }

    @Test
    fun `output limits and content filters cannot complete a reply or publish calls`() {
        val cases = listOf("length" to ModelErrorKind.OUTPUT_LIMIT, "content_filter" to ModelErrorKind.CONTENT_FILTERED)
        for ((reason, expectedError) in cases) {
            val fragment = """{"index":0,"id":"call_0","function":{"name":"read","arguments":"{}"}}"""
            val chunk = """data: {"choices":[{"index":0,"delta":{"tool_calls":[$fragment]},""" +
                """"finish_reason":"$reason"}]}"""
            withServer { it.respond(200, "text/event-stream", "$chunk\n\ndata: [DONE]\n\n") }.use { fixture ->
                val events = mutableListOf<ModelEvent>()
                val failure = assertThrows(ModelException::class.java) {
                    runBlocking { model.stream(fixture.profile, FIXTURE_KEY, messages).toList(events) }
                }
                assertEquals(expectedError, failure.kind)
                assertEquals(emptyList<ModelEvent>(), events)
            }
        }
    }

    @Test
    fun `URL validation allows HTTPS and restricts cleartext to opted-in literal loopback`() {
        val endpoint = ModelProfile(baseUrl = "https://example.test/compat/v1/").completionEndpoint()
        assertEquals("https://example.test/compat/v1/chat/completions", endpoint.toString())
        val loopback = ModelProfile(baseUrl = "http://127.0.0.1:9347/v1")
        assertThrows(IllegalArgumentException::class.java) { loopback.completionEndpoint() }
        assertEquals("http://127.0.0.1:9347/v1/chat/completions", loopback.completionEndpoint(true).toString())
        assertFailure(ModelProfile(baseUrl = "http://example.test/v1"), ModelErrorKind.INVALID_REQUEST)
        assertFailure(ModelProfile(baseUrl = "https://$FIXTURE_KEY@example.test/v1"), ModelErrorKind.INVALID_REQUEST)
    }

    private fun assertFailure(profile: ModelProfile, expected: ModelErrorKind): ModelException {
        val failure = assertThrows(ModelException::class.java) {
            runBlocking { model.stream(profile, FIXTURE_KEY, messages).toList() }
        }
        assertEquals(expected, failure.kind)
        return failure
    }

    private fun withServer(handler: (HttpExchange) -> Unit): LocalFixture {
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/compat/v1/chat/completions") { exchange -> exchange.use(handler) }
        server.start()
        return LocalFixture(server)
    }

    private fun HttpExchange.respond(status: Int, contentType: String, body: String) {
        val bytes = body.toByteArray()
        responseHeaders.set("Content-Type", contentType)
        sendResponseHeaders(status, bytes.size.toLong())
        responseBody.use { it.write(bytes) }
    }

    private class LocalFixture(private val server: HttpServer) : AutoCloseable {
        val profile = ModelProfile(
            baseUrl = "http://127.0.0.1:${server.address.port}/compat/v1/",
            model = "fixture-model",
        )

        override fun close() {
            server.stop(0)
        }
    }

    private data class CapturedRequest(
        val method: String,
        val path: String,
        val authorization: String,
        val accept: String,
        val contentType: String,
        val body: String,
    ) {
        companion object {
            fun from(exchange: HttpExchange): CapturedRequest = CapturedRequest(
                exchange.requestMethod,
                exchange.requestURI.path,
                exchange.requestHeaders.getFirst("Authorization"),
                exchange.requestHeaders.getFirst("Accept"),
                exchange.requestHeaders.getFirst("Content-Type"),
                exchange.requestBody.use { String(it.readBytes(), Charsets.UTF_8) },
            )
        }
    }

    private companion object {
        const val FIXTURE_KEY = "fake-test-credential"
    }
}
