package io.github.zhangbin002.driveragent.protocol.openai

import io.github.zhangbin002.driveragent.domain.chat.ChatMessage
import io.github.zhangbin002.driveragent.domain.chat.ChatRole
import io.github.zhangbin002.driveragent.domain.chat.ToolCall
import io.github.zhangbin002.driveragent.domain.chat.ToolDefinition
import com.google.gson.JsonArray
import com.google.gson.JsonNull
import com.google.gson.JsonObject

object OpenAiCodec {
    fun encodeRequest(
        model: String,
        messages: List<ChatMessage>,
        tools: List<ToolDefinition> = emptyList(),
        maxOutputTokens: Int? = null,
        endpointHost: String? = null,
    ): String {
        require(model.isNotBlank() && messages.isNotEmpty())
        require(maxOutputTokens == null || maxOutputTokens > 0)
        return JsonObject().apply {
            addProperty("model", model)
            addProperty("stream", true)
            add("messages", JsonArray().apply { messages.forEach { add(encodeMessage(it)) } })
            if (tools.isNotEmpty()) {
                add("tools", JsonArray().apply { tools.forEach { add(encodeTool(it)) } })
            }
            if (maxOutputTokens != null) addProperty(outputTokenField(model, endpointHost), maxOutputTokens)
        }.toString()
    }

    private fun outputTokenField(model: String, endpointHost: String?): String {
        val isOpenAi = endpointHost?.trimEnd('.')?.equals("api.openai.com", ignoreCase = true) == true
        return if (isOpenAi && reasoningModel.matches(model)) "max_completion_tokens" else "max_tokens"
    }

    private val reasoningModel = Regex("o[134](-.+)?")

    fun newStream(): OpenAiStreamDecoder = OpenAiStreamDecoder()

    fun decodeError(body: String): OpenAiErrorKind = try {
        parseObject(body).optionalObject("error")?.let(::classifyError) ?: OpenAiErrorKind.API
    } catch (_: OpenAiProtocolException) {
        OpenAiErrorKind.API
    }

    private fun encodeMessage(message: ChatMessage): JsonObject = JsonObject().apply {
        require(message.role == ChatRole.ASSISTANT || message.toolCalls.isEmpty())
        require((message.role == ChatRole.TOOL) == (message.toolCallId != null))
        require(message.toolCallId?.isNotBlank() != false)
        addProperty("role", message.role.name.lowercase())
        if (message.content.isEmpty() && message.toolCalls.isNotEmpty()) {
            add("content", JsonNull.INSTANCE)
        } else {
            addProperty("content", message.content)
        }
        message.toolCallId?.let { addProperty("tool_call_id", it) }
        if (message.toolCalls.isNotEmpty()) {
            add("tool_calls", JsonArray().apply { message.toolCalls.forEach { add(encodeCall(it)) } })
        }
    }

    private fun encodeCall(call: ToolCall): JsonObject = JsonObject().apply {
        require(call.id.isNotBlank() && call.name.isNotBlank())
        parseObject(call.argumentsJson)
        addProperty("id", call.id)
        addProperty("type", "function")
        add("function", JsonObject().apply {
            addProperty("name", call.name)
            addProperty("arguments", call.argumentsJson)
        })
    }

    private fun encodeTool(tool: ToolDefinition): JsonObject = JsonObject().apply {
        require(tool.name.isNotBlank())
        addProperty("type", "function")
        add("function", JsonObject().apply {
            addProperty("name", tool.name)
            addProperty("description", tool.description)
            add("parameters", parseObject(tool.parametersJson))
        })
    }
}
