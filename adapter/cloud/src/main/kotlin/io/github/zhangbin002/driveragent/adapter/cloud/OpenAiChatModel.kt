package io.github.zhangbin002.driveragent.adapter.cloud

import io.github.zhangbin002.driveragent.domain.chat.ChatMessage
import io.github.zhangbin002.driveragent.domain.chat.ModelProfile
import io.github.zhangbin002.driveragent.domain.chat.ToolDefinition
import io.github.zhangbin002.driveragent.ports.model.ChatModel
import io.github.zhangbin002.driveragent.ports.model.ModelErrorKind
import io.github.zhangbin002.driveragent.ports.model.ModelEvent
import io.github.zhangbin002.driveragent.ports.model.ModelException
import io.github.zhangbin002.driveragent.protocol.openai.OpenAiCodec
import io.github.zhangbin002.driveragent.protocol.openai.OpenAiErrorKind
import io.github.zhangbin002.driveragent.protocol.openai.OpenAiProtocolException
import io.github.zhangbin002.driveragent.protocol.openai.OpenAiStreamEvent
import java.io.IOException
import java.net.HttpURLConnection
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody

class OpenAiChatModel(private val allowLoopbackHttp: Boolean = false) : ChatModel {
    private val client = OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()
    private val loopbackClient by lazy { client.newBuilder().proxy(Proxy.NO_PROXY).build() }

    override fun stream(
        profile: ModelProfile,
        apiKey: String,
        messages: List<ChatMessage>,
        tools: List<ToolDefinition>,
        maxOutputTokens: Int?,
    ): Flow<ModelEvent> = channelFlow {
        val request = buildRequest(profile, apiKey, messages, tools, maxOutputTokens)
        val requestClient = if (request.url.isHttps) client else loopbackClient
        val call = requestClient.newCall(request)
        val cancelCall = launch(start = CoroutineStart.UNDISPATCHED) {
            // Register before the blocking read so cancellation needs no free IO worker.
            suspendCancellableCoroutine<Unit> { continuation ->
                continuation.invokeOnCancellation { call.cancel() }
            }
        }
        try {
            call.execute().use { response -> readResponse(response) { send(it) } }
        } catch (_: OpenAiProtocolException) {
            throw ModelException(ModelErrorKind.PROTOCOL)
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
            throw ModelException(ModelErrorKind.TRANSPORT)
        } finally {
            cancelCall.cancel()
        }
    }.flowOn(Dispatchers.IO)

    private fun buildRequest(
        profile: ModelProfile,
        apiKey: String,
        messages: List<ChatMessage>,
        tools: List<ToolDefinition>,
        maxOutputTokens: Int?,
    ): Request = try {
        require(profile.contextWindow > 0 && apiKey.isNotBlank())
        val endpoint = profile.completionEndpoint(allowLoopbackHttp)
        val body = OpenAiCodec.encodeRequest(profile.model, messages, tools, maxOutputTokens, endpoint.host)
        Request.Builder()
            .url(endpoint.toASCIIString())
            .header("Authorization", "Bearer $apiKey")
            .header("Accept", EVENT_STREAM)
            .post(body.toRequestBody(JSON))
            .build()
    } catch (_: IllegalArgumentException) {
        throw ModelException(ModelErrorKind.INVALID_REQUEST)
    } catch (_: OpenAiProtocolException) {
        throw ModelException(ModelErrorKind.INVALID_REQUEST)
    }

    private suspend fun readResponse(response: Response, emit: suspend (ModelEvent) -> Unit) {
        if (!response.isSuccessful) throw responseError(response.code, response.body)
        readEventStream(eventStreamBody(response), emit)
    }

    private fun eventStreamBody(response: Response): ResponseBody {
        val body = response.body ?: throw ModelException(ModelErrorKind.PROTOCOL)
        val contentType = body.contentType()
        if (contentType?.type != "text" || contentType.subtype != "event-stream") {
            throw ModelException(readError(body).toModelKind(ModelErrorKind.PROTOCOL))
        }
        return body
    }

    private suspend fun readEventStream(body: ResponseBody, emit: suspend (ModelEvent) -> Unit) {
        val decoder = OpenAiCodec.newStream()
        val reader = SseLineReader(body.source().inputStream().reader(Charsets.UTF_8).buffered())
        while (!decoder.isTerminated) {
            currentCoroutineContext().ensureActive()
            val line = reader.readLine() ?: break
            when (val event = decoder.acceptLine(line)) {
                is OpenAiStreamEvent.TextDelta -> emit(ModelEvent.TextDelta(event.text))
                is OpenAiStreamEvent.Done -> {
                    if (event.calls.isNotEmpty()) emit(ModelEvent.ToolCalls(event.calls))
                    emit(ModelEvent.Completed)
                }
                is OpenAiStreamEvent.Error -> throw ModelException(event.kind.toModelKind(ModelErrorKind.HTTP))
                null -> Unit
            }
        }
        decoder.endOfInput()
    }

    private fun responseError(status: Int, body: ResponseBody?): ModelException {
        val kind = when (status) {
            HttpURLConnection.HTTP_UNAUTHORIZED, HttpURLConnection.HTTP_FORBIDDEN -> ModelErrorKind.AUTHENTICATION
            else -> body?.let(::readError)?.toModelKind(ModelErrorKind.HTTP) ?: ModelErrorKind.HTTP
        }
        return ModelException(kind, status)
    }

    private fun readError(body: ResponseBody): OpenAiErrorKind = try {
        val source = body.source()
        if (source.request(MAX_ERROR_BYTES + 1)) OpenAiErrorKind.API else OpenAiCodec.decodeError(source.readUtf8())
    } catch (_: IOException) {
        OpenAiErrorKind.API
    }

    private fun OpenAiErrorKind.toModelKind(fallback: ModelErrorKind): ModelErrorKind = when (this) {
        OpenAiErrorKind.CONTEXT_LIMIT -> ModelErrorKind.CONTEXT_LIMIT
        OpenAiErrorKind.AUTHENTICATION -> ModelErrorKind.AUTHENTICATION
        OpenAiErrorKind.OUTPUT_LIMIT -> ModelErrorKind.OUTPUT_LIMIT
        OpenAiErrorKind.CONTENT_FILTERED -> ModelErrorKind.CONTENT_FILTERED
        OpenAiErrorKind.API -> fallback
    }

    private companion object {
        const val EVENT_STREAM = "text/event-stream"
        const val MAX_ERROR_BYTES = 65_536L
        const val READ_TIMEOUT_SECONDS = 60L
        val JSON = "application/json".toMediaType()
    }
}
