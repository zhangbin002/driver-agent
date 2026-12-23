package com.driveragent.vehicle.application.chat

import com.driveragent.vehicle.domain.chat.ChatMessage
import com.driveragent.vehicle.domain.chat.ChatRole
import com.driveragent.vehicle.domain.chat.ModelProfile
import com.driveragent.vehicle.domain.chat.ToolCall
import com.driveragent.vehicle.domain.chat.ToolDefinition
import com.driveragent.vehicle.ports.entry.ChatTurnStatus
import com.driveragent.vehicle.ports.model.ChatModel
import com.driveragent.vehicle.ports.model.ModelEvent
import com.driveragent.vehicle.ports.storage.ChatHistory
import com.driveragent.vehicle.ports.storage.ChatStore
import com.driveragent.vehicle.ports.storage.ChatSummary
import com.driveragent.vehicle.ports.storage.ModelSettingsStore
import com.driveragent.vehicle.ports.storage.SavedModelSettings
import com.driveragent.vehicle.ports.storage.StoredChatTurn
import com.driveragent.vehicle.runtime.agent.ConversationAgent
import com.driveragent.vehicle.runtime.agent.TurnSkills
import com.driveragent.vehicle.runtime.context.ContextWindow
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatSessionUseCaseTest {
    @Test
    fun cancellationPersistsPairedToolsAndKeepsSessionReadyForNextTurn() = runBlocking {
        withTimeout(TEST_TIMEOUT) {
            val reachedSecondTool = CompletableDeferred<Unit>()
            val store = MemoryChatStore()
            val model = ToolModel()
            val agent = ConversationAgent(model, ContextWindow()) {
                TurnSkills(tools = listOf(ToolDefinition("temperature", "Read temperature", "{}"))) { _, call ->
                    if (call.id == "first") {
                        "20 C"
                    } else {
                        reachedSecondTool.complete(Unit)
                        awaitCancellation()
                    }
                }
            }
            val session = ChatSessionUseCase(agent, store, InMemorySettings())
            val pending = launch { session.sendText("Check temperature") }
            reachedSecondTool.await()
            assertEquals("checking", session.turnState.value.assistantDraft)
            session.cancelTurn()
            pending.join()
            assertEquals(ChatTurnStatus.CANCELLED, session.turnState.value.status)
            assertInterruptedBatch(store)
            session.sendText("Continue")
            assertEquals(ChatTurnStatus.COMPLETED, session.turnState.value.status)
            assertEquals("ready", session.messages.value.last().content)
            assertEquals(2, store.load().turns.size)
        }
    }

    private suspend fun assertInterruptedBatch(store: ChatStore) {
        val messages = store.load().turns.single().messages
        assertEquals(listOf(ChatRole.USER, ChatRole.ASSISTANT, ChatRole.TOOL, ChatRole.TOOL), messages.map { it.role })
        assertEquals(listOf("first", "second"), messages.drop(2).map { it.toolCallId })
        assertEquals("20 C", messages[2].content)
        assertTrue(messages.last().content.contains("interrupted"))
    }

    private class ToolModel : ChatModel {
        private var requests = 0

        override fun stream(
            profile: ModelProfile,
            apiKey: String,
            messages: List<ChatMessage>,
            tools: List<ToolDefinition>,
            maxOutputTokens: Int?,
        ) = flow {
            if (requests++ == 0) {
                emit(ModelEvent.TextDelta("checking"))
                val calls = listOf(ToolCall("first", "temperature", "{}"), ToolCall("second", "temperature", "{}"))
                emit(ModelEvent.ToolCalls(calls))
            } else {
                emit(ModelEvent.TextDelta("ready"))
            }
            emit(ModelEvent.Completed)
        }
    }

    private class MemoryChatStore : ChatStore {
        private val turns = linkedMapOf<String, List<ChatMessage>>()
        private var summary: ChatSummary? = null

        override suspend fun load() = ChatHistory(turns.map { (id, messages) -> StoredChatTurn(id, messages) }, summary)

        override suspend fun append(turnId: String, messages: List<ChatMessage>) {
            turns[turnId] = turns[turnId].orEmpty() + messages
        }

        override suspend fun saveSummary(summary: ChatSummary) {
            this.summary = summary
        }
    }

    private class InMemorySettings : ModelSettingsStore {
        override suspend fun load() = SavedModelSettings(ModelProfile(), "key")
        override suspend fun save(settings: SavedModelSettings) = Unit
    }

    private companion object {
        const val TEST_TIMEOUT = 5_000L
    }
}
