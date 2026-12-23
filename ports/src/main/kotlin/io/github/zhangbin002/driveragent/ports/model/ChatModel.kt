package io.github.zhangbin002.driveragent.ports.model

import io.github.zhangbin002.driveragent.domain.chat.ChatMessage
import io.github.zhangbin002.driveragent.domain.chat.ModelProfile
import io.github.zhangbin002.driveragent.domain.chat.ToolCall
import io.github.zhangbin002.driveragent.domain.chat.ToolDefinition
import kotlinx.coroutines.flow.Flow

interface ChatModel {
    /** Opens a model request for each collection. Failures are raised on the flow. */
    fun stream(
        profile: ModelProfile,
        apiKey: String,
        messages: List<ChatMessage>,
        tools: List<ToolDefinition> = emptyList(),
        maxOutputTokens: Int? = null,
    ): Flow<ModelEvent>
}

sealed interface ModelEvent {
    data class TextDelta(val text: String) : ModelEvent
    data class ToolCalls(val calls: List<ToolCall>) : ModelEvent
    data object Completed : ModelEvent
}

enum class ModelErrorKind {
    CONTEXT_LIMIT,
    AUTHENTICATION,
    OUTPUT_LIMIT,
    CONTENT_FILTERED,
    HTTP,
    TRANSPORT,
    PROTOCOL,
    INVALID_REQUEST,
}

class ModelException(val kind: ModelErrorKind, val statusCode: Int? = null) : RuntimeException(
    when (kind) {
        ModelErrorKind.CONTEXT_LIMIT -> "The model context limit was exceeded."
        ModelErrorKind.AUTHENTICATION -> "Model authentication failed."
        ModelErrorKind.OUTPUT_LIMIT -> "The model reached its output token limit before completing the reply."
        ModelErrorKind.CONTENT_FILTERED -> "The model's content filter blocked the reply."
        ModelErrorKind.HTTP -> "The model API returned an HTTP error ($statusCode)."
        ModelErrorKind.TRANSPORT -> "The model API could not be reached or the connection was interrupted."
        ModelErrorKind.PROTOCOL -> "The model API returned a malformed or incomplete response."
        ModelErrorKind.INVALID_REQUEST -> "The model request is invalid."
    },
)
