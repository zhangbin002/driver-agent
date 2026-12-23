package io.github.zhangbin002.driveragent.protocol.openai

import io.github.zhangbin002.driveragent.domain.chat.ToolCall
import com.google.gson.JsonArray
import com.google.gson.JsonObject

sealed interface OpenAiStreamEvent {
    data class TextDelta(val text: String) : OpenAiStreamEvent
    data class Done(val calls: List<ToolCall>) : OpenAiStreamEvent
    data class Error(val kind: OpenAiErrorKind) : OpenAiStreamEvent
}

/** Decodes successive SSE lines from one Chat Completions response. */
class OpenAiStreamDecoder internal constructor() {
    private val data = StringBuilder()
    private val calls = sortedMapOf<Int, ToolCallParts>()
    private var firstLine = true
    private var finishReason: String? = null

    var isTerminated: Boolean = false
        private set

    fun acceptLine(line: String): OpenAiStreamEvent? {
        verify(!isTerminated)
        val text = if (firstLine) line.removePrefix("\uFEFF") else line
        firstLine = false
        if (text.isEmpty()) return dispatchEvent()
        if (text.substringBefore(':') == "data") appendData(text.substringAfter(':', "").removePrefix(" "))
        return null
    }

    fun endOfInput() {
        verify(isTerminated)
    }

    private fun appendData(value: String) {
        verify(value.length < MAX_EVENT_CHARS - data.length)
        data.append(value).append('\n')
    }

    private fun dispatchEvent(): OpenAiStreamEvent? {
        if (data.isEmpty()) return null
        val payload = data.dropLast(1).toString()
        data.clear()
        if (payload == "[DONE]") return complete()
        val frame = parseObject(payload)
        frame.optionalObject("error")?.let { return terminateWithError(classifyError(it)) }
        return decodeChoices(frame.optionalArray("choices") ?: throw OpenAiProtocolException())
    }

    private fun decodeChoices(choices: JsonArray): OpenAiStreamEvent? {
        if (choices.isEmpty()) return null
        verify(choices.size() == 1 && finishReason == null)
        val choice = choices.single().requireObject()
        verify(choice.requiredIndex("index") == 0)
        val delta = choice.optionalObject("delta")
        delta?.optionalArray("tool_calls")?.forEach { appendCall(it.requireObject()) }
        finishReason = choice.optionalString("finish_reason")
        val text = delta?.optionalString("content")
        return text?.takeIf { it.isNotEmpty() }?.let { OpenAiStreamEvent.TextDelta(it) }
    }

    private fun appendCall(fragment: JsonObject) {
        val index = fragment.requiredIndex("index")
        verify(index < MAX_CALLS)
        calls.getOrPut(index, ::ToolCallParts).append(fragment)
    }

    private fun complete(): OpenAiStreamEvent {
        val failure = when (finishReason) {
            "stop", "tool_calls" -> null
            "length" -> OpenAiErrorKind.OUTPUT_LIMIT
            "content_filter" -> OpenAiErrorKind.CONTENT_FILTERED
            else -> throw OpenAiProtocolException()
        }
        return if (failure == null) assembleCalls() else terminateWithError(failure)
    }

    private fun assembleCalls(): OpenAiStreamEvent.Done {
        verify(finishReason != "tool_calls" || calls.isNotEmpty())
        val assembled = calls.entries.mapIndexed { index, (receivedIndex, parts) ->
            verify(index == receivedIndex)
            parts.complete()
        }
        verify(assembled.map(ToolCall::id).toSet().size == assembled.size)
        isTerminated = true
        return OpenAiStreamEvent.Done(assembled)
    }

    private fun terminateWithError(kind: OpenAiErrorKind): OpenAiStreamEvent.Error {
        isTerminated = true
        return OpenAiStreamEvent.Error(kind)
    }

    private companion object {
        const val MAX_EVENT_CHARS = 1_048_576
        const val MAX_CALLS = 128
    }
}

private class ToolCallParts {
    private val id = StringBuilder()
    private val name = StringBuilder()
    private val arguments = StringBuilder()

    fun append(fragment: JsonObject) {
        val type = fragment.optionalString("type")
        verify(type == null || type == "function")
        appendPart(id, fragment.optionalString("id"))
        val function = fragment.optionalObject("function") ?: return
        appendPart(name, function.optionalString("name"))
        appendPart(arguments, function.optionalString("arguments"))
    }

    fun complete(): ToolCall {
        val json = arguments.toString()
        verify(id.isNotBlank() && name.isNotBlank())
        parseObject(json)
        return ToolCall(id.toString(), name.toString(), json)
    }

    private fun appendPart(part: StringBuilder, fragment: String?) {
        if (fragment == null) return
        verify(fragment.length <= MAX_PART_CHARS - part.length)
        part.append(fragment)
    }

    private companion object {
        const val MAX_PART_CHARS = 1_048_576
    }
}

private fun verify(valid: Boolean) {
    if (!valid) throw OpenAiProtocolException()
}
