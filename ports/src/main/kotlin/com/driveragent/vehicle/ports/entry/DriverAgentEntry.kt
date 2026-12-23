package com.driveragent.vehicle.ports.entry

import com.driveragent.vehicle.domain.chat.ChatMessage
import kotlinx.coroutines.flow.StateFlow

interface ChatSession {
    val messages: StateFlow<List<ChatMessage>>
    val turnState: StateFlow<ChatTurnState>
    suspend fun load()
    suspend fun sendText(text: String)
    fun cancelTurn()
}

data class ChatTurnState(
    val status: ChatTurnStatus = ChatTurnStatus.IDLE,
    val assistantDraft: String = "",
    val toolName: String? = null,
    val error: String? = null,
)

enum class ChatTurnStatus { IDLE, RUNNING, COMPLETED, CANCELLED, FAILED }

interface WorkflowRuntime {
    suspend fun start()
    suspend fun stop()
}
