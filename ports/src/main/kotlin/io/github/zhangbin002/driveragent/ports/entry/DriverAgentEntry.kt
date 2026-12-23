package io.github.zhangbin002.driveragent.ports.entry

import io.github.zhangbin002.driveragent.domain.chat.ChatMessage
import kotlinx.coroutines.flow.StateFlow

interface ChatSession {
    val messages: StateFlow<List<ChatMessage>>
    suspend fun sendText(text: String)
    fun cancelTurn()
}

interface WorkflowRuntime {
    suspend fun start()
    suspend fun stop()
}
