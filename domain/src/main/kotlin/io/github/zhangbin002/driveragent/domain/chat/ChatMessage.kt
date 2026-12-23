package io.github.zhangbin002.driveragent.domain.chat

data class ChatMessage(val role: ChatRole, val content: String)

enum class ChatRole { USER, ASSISTANT }
