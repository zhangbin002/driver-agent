package com.driveragent.vehicle.runtime.agent

import com.driveragent.vehicle.domain.chat.ChatMessage
import com.driveragent.vehicle.domain.chat.ChatRole
import com.driveragent.vehicle.domain.chat.ModelProfile
import com.driveragent.vehicle.domain.chat.ToolCall
import com.driveragent.vehicle.domain.chat.ToolDefinition
import com.driveragent.vehicle.ports.model.ChatModel
import com.driveragent.vehicle.ports.model.ModelErrorKind
import com.driveragent.vehicle.ports.model.ModelEvent
import com.driveragent.vehicle.ports.model.ModelException
import com.driveragent.vehicle.ports.storage.ChatHistory
import com.driveragent.vehicle.ports.storage.ChatSummary
import com.driveragent.vehicle.ports.storage.SavedModelSettings
import com.driveragent.vehicle.ports.storage.StoredChatTurn
import com.driveragent.vehicle.runtime.context.ContextTooLarge
import com.driveragent.vehicle.runtime.context.ContextWindow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ConversationAgentTest {
    @Test
    fun retriesModelRequestWithPairedToolsAndReusesRepeatedCall() = runBlocking {
        val model = ScriptedModel(
            response(ModelEvent.ToolCalls(listOf(toolCall))),
            listOf(ModelEvent.TextDelta("discarded")),
            response(ModelEvent.ToolCalls(listOf(toolCall))),
            response(ModelEvent.TextDelta("done")),
            rejectedRequests = setOf(1),
        )
        var executions = 0
        var preparations = 0
        val agent = ConversationAgent(model, ContextWindow()) {
            preparations++
            TurnSkills(listOf("Skill instructions"), listOf(tool)) { turnId, call ->
                assertEquals("current", turnId)
                assertEquals(toolCall, call)
                executions++
                "success"
            }
        }

        val events = agent.run(request()).toList()
        val results = events.filterIsInstance<ChatEvent.ToolResult>().map { it.message }
        assertEquals(1, preparations)
        assertEquals(1, executions)
        assertEquals(results.first(), results.last())
        assertEquals(toolCall.id, results.first().toolCallId)
        assertEquals(model.requests[1].messages, model.requests[2].messages)
        assertEquals(toolCall, model.requests[2].messages.takeLast(2).first().toolCalls.single())
        assertTrue(model.requests[2].output < model.requests[1].output)
        assertTrue(events.contains(ChatEvent.Draft("")))
        assertEquals(ChatEvent.Reply(ChatMessage(ChatRole.ASSISTANT, "done")), events.last())
    }

    @Test
    fun compressesWholeOlderTurnsAndUsesRecentToolPair() = runBlocking {
        val first = StoredChatTurn("first", listOf(ChatMessage(ChatRole.ASSISTANT, "original raw history")))
        val existing = ChatSummary(first.id, "previous preference")
        val history = ChatHistory(listOf(first, oldTurn, recentToolTurn), existing)
        val model = ScriptedModel(
            response(ModelEvent.TextDelta("past preferences")),
            response(ModelEvent.TextDelta("done")),
        )
        val events = ConversationAgent(model, ContextWindow()).run(request(history, contextWindow = 760)).toList()
        val summary = events.filterIsInstance<ChatEvent.Summary>().single().value
        val summarization = model.requests.first().messages.last().content
        val context = model.requests.last().messages
        assertEquals(oldTurn.id, summary.throughTurnId)
        assertTrue(summarization.contains(oldTurn.messages.first().content))
        assertTrue(summarization.contains(existing.text))
        assertFalse(summarization.contains(first.messages.first().content))
        assertTrue(context.any { it.content.contains(summary.text) })
        assertFalse(context.contains(oldTurn.messages.first()))
        assertEquals(recentToolTurn.messages, context.dropLast(1).takeLast(recentToolTurn.messages.size))
    }

    @Test
    fun fallsBackToWholeTurnTrimmingWhenSummarizationFails() = runBlocking {
        val history = ChatHistory(listOf(oldTurn, recentToolTurn))
        val model = ScriptedModel(emptyList(), response(ModelEvent.TextDelta("done")), rejectedRequests = setOf(0))
        val events = ConversationAgent(model, ContextWindow()).run(request(history, contextWindow = 700)).toList()
        val context = model.requests.last().messages
        assertTrue(events.none { it is ChatEvent.Summary })
        assertFalse(context.contains(oldTurn.messages.first()))
        assertEquals(recentToolTurn.messages, context.dropLast(1).takeLast(recentToolTurn.messages.size))
    }

    @Test
    fun reportsContextLimitAfterOneRetry() = runBlocking {
        val model = ScriptedModel(emptyList(), emptyList(), rejectedRequests = setOf(0, 1))
        val result = runCatching { ConversationAgent(model, ContextWindow()).run(request()).toList() }
        assertTrue(result.exceptionOrNull() is ContextTooLarge)
        assertEquals(2, model.requests.size)
    }

    private fun request(history: ChatHistory = ChatHistory(), contextWindow: Int = 2_048) = TurnRequest(
        "current",
        ChatMessage(ChatRole.USER, "Check climate"),
        history,
        SavedModelSettings(ModelProfile(contextWindow = contextWindow), "key"),
    )

    private fun response(vararg events: ModelEvent) = events.toList() + ModelEvent.Completed

    private class ScriptedModel(
        vararg replies: List<ModelEvent>,
        private val rejectedRequests: Set<Int> = emptySet(),
    ) : ChatModel {
        private val script = replies.toList()
        val requests = mutableListOf<Request>()

        override fun stream(
            profile: ModelProfile,
            apiKey: String,
            messages: List<ChatMessage>,
            tools: List<ToolDefinition>,
            maxOutputTokens: Int?,
        ): Flow<ModelEvent> = flow {
            val index = requests.size
            requests += Request(messages, checkNotNull(maxOutputTokens))
            script[index].forEach { emit(it) }
            if (index in rejectedRequests) throw ModelException(ModelErrorKind.CONTEXT_LIMIT)
        }
    }

    private data class Request(val messages: List<ChatMessage>, val output: Int)

    private companion object {
        val toolCall = ToolCall("call", "climate", "{}")
        val tool = ToolDefinition("climate", "Read temperature", "{}")
        val oldTurn = StoredChatTurn(
            "old",
            listOf(ChatMessage(ChatRole.USER, "Remember ".repeat(31)), ChatMessage(ChatRole.ASSISTANT, "Noted")),
        )
        val recentToolTurn = StoredChatTurn(
            "recent",
            listOf(
                ChatMessage(ChatRole.USER, "What is the temperature?"),
                ChatMessage(ChatRole.ASSISTANT, "", listOf(toolCall)),
                ChatMessage(ChatRole.TOOL, "20 C", toolCallId = toolCall.id),
                ChatMessage(ChatRole.ASSISTANT, "It is 20 C."),
            ),
        )
    }
}
