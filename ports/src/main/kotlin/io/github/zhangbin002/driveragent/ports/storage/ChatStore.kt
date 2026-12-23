package io.github.zhangbin002.driveragent.ports.storage

import io.github.zhangbin002.driveragent.domain.chat.ChatMessage

interface ChatStore {
    suspend fun load(): ChatHistory

    /** Append the group atomically, creating the turn if needed. Preserve turn and message order. */
    suspend fun append(turnId: String, messages: List<ChatMessage>)

    /** Replace the rolling summary independently of the lossless message history. */
    suspend fun saveSummary(summary: ChatSummary)
}

data class ChatHistory(
    val turns: List<StoredChatTurn> = emptyList(),
    val summary: ChatSummary? = null,
)

data class StoredChatTurn(val id: String, val messages: List<ChatMessage>)

data class ChatSummary(val throughTurnId: String, val text: String)
