package io.github.zhangbin002.driveragent.domain.chat

data class ChatMessage(
    val role: ChatRole,
    val content: String,
    val toolCalls: List<ToolCall> = emptyList(),
    val toolCallId: String? = null,
)

enum class ChatRole { SYSTEM, USER, ASSISTANT, TOOL }

data class ToolDefinition(val name: String, val description: String, val parametersJson: String)

data class ToolCall(val id: String, val name: String, val argumentsJson: String)
