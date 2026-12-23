package com.driveragent.vehicle.runtime.agent

import com.driveragent.vehicle.domain.chat.ChatMessage
import com.driveragent.vehicle.domain.chat.ChatRole
import com.driveragent.vehicle.domain.chat.ToolCall
import com.driveragent.vehicle.domain.chat.ToolDefinition
import com.driveragent.vehicle.ports.model.ChatModel
import com.driveragent.vehicle.ports.model.ModelErrorKind
import com.driveragent.vehicle.ports.model.ModelEvent
import com.driveragent.vehicle.ports.model.ModelException
import com.driveragent.vehicle.ports.storage.ChatHistory
import com.driveragent.vehicle.ports.storage.ChatSummary
import com.driveragent.vehicle.ports.storage.SavedModelSettings
import com.driveragent.vehicle.runtime.context.ContextRequest
import com.driveragent.vehicle.runtime.context.ContextTooLarge
import com.driveragent.vehicle.runtime.context.ContextWindow
import com.driveragent.vehicle.runtime.context.PreparedContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow

class TurnSkills(
    val instructions: List<String> = emptyList(),
    val tools: List<ToolDefinition> = emptyList(),
    val execute: suspend (turnId: String, call: ToolCall) -> String = { _, _ -> "Tool unavailable." },
)

class TurnRequest(
    val id: String,
    val userMessage: ChatMessage,
    val history: ChatHistory,
    val settings: SavedModelSettings,
)

sealed interface ChatEvent {
    data class Draft(val text: String) : ChatEvent
    data class Summary(val value: ChatSummary) : ChatEvent
    data class ToolBatch(val message: ChatMessage) : ChatEvent
    data class ToolStarted(val call: ToolCall) : ChatEvent
    data class ToolResult(val message: ChatMessage) : ChatEvent
    data class Reply(val message: ChatMessage) : ChatEvent
}

class ConversationAgent(
    private val model: ChatModel,
    private val contextWindow: ContextWindow,
    private val skills: suspend () -> TurnSkills = { TurnSkills() },
) {
    fun run(request: TurnRequest): Flow<ChatEvent> = flow {
        val turn = ActiveTurn(request, skills())
        repeat(MAX_TOOL_ROUNDS + 1) { round ->
            val response = requestReply(turn, this)
            if (response.toolCalls.isEmpty()) {
                emit(ChatEvent.Reply(turn.finalReply(response)))
                return@flow
            }
            check(round < MAX_TOOL_ROUNDS) { "The conversation exceeded the tool round limit." }
            executeTools(turn, response, this)
        }
    }

    private suspend fun requestReply(turn: ActiveTurn, collector: FlowCollector<ChatEvent>): ChatMessage {
        val prepared = prepare(turn, collector, turn.retryBase)
        try {
            return readReply(turn, prepared, collector)
        } catch (failure: ModelException) {
            val contextFailure = contextFailure(failure, turn.retryBase != null)
            if (contextFailure != null) throw contextFailure
        }
        turn.retryBase = prepared
        collector.emit(ChatEvent.Draft(""))
        val retry = prepare(turn, collector, prepared)
        return try {
            readReply(turn, retry, collector)
        } catch (failure: ModelException) {
            throw if (failure.kind == ModelErrorKind.CONTEXT_LIMIT) ContextTooLarge() else failure
        }
    }

    private fun contextFailure(failure: ModelException, retryUsed: Boolean): RuntimeException? = when {
        failure.kind != ModelErrorKind.CONTEXT_LIMIT -> failure
        retryUsed -> ContextTooLarge()
        else -> null
    }

    private suspend fun prepare(
        turn: ActiveTurn,
        collector: FlowCollector<ChatEvent>,
        previous: PreparedContext? = null,
    ): PreparedContext {
        val context = contextWindow.prepare(turn.contextRequest(), previous) { messages, output ->
            summarize(turn.request.settings, messages, output)
        }
        context.newSummary?.let { summary ->
            collector.emit(ChatEvent.Summary(summary))
            turn.summary = summary
        }
        return context
    }

    private suspend fun readReply(
        turn: ActiveTurn,
        context: PreparedContext,
        collector: FlowCollector<ChatEvent>,
    ): ChatMessage = readModel(
        turn.request.settings,
        context.messages,
        turn.skills.tools,
        context.maxOutputTokens,
    ) { collector.emit(ChatEvent.Draft(it)) }

    private suspend fun summarize(
        settings: SavedModelSettings,
        messages: List<ChatMessage>,
        output: Int,
    ): String? = try {
        readModel(settings, messages, emptyList(), output) {}.takeIf { it.toolCalls.isEmpty() }?.content
    } catch (_: ModelException) {
        null
    }

    private suspend fun readModel(
        settings: SavedModelSettings,
        messages: List<ChatMessage>,
        tools: List<ToolDefinition>,
        output: Int,
        onDraft: suspend (String) -> Unit,
    ): ChatMessage {
        val reply = ModelReply()
        model.stream(settings.profile, settings.apiKey, messages, tools, output).collect { event ->
            reply.accept(event)
            if (event is ModelEvent.TextDelta) onDraft(reply.text.toString())
        }
        return reply.message()
    }

    private suspend fun executeTools(
        turn: ActiveTurn,
        response: ChatMessage,
        collector: FlowCollector<ChatEvent>,
    ) {
        collector.emit(ChatEvent.ToolBatch(response))
        turn.messages.add(response)
        for (call in response.toolCalls) {
            collector.emit(ChatEvent.ToolStarted(call))
            val result = toolResult(turn, call)
            collector.emit(ChatEvent.ToolResult(result))
            turn.messages.add(result)
        }
        collector.emit(ChatEvent.Draft(""))
    }

    private suspend fun toolResult(turn: ActiveTurn, call: ToolCall): ChatMessage {
        val cached = turn.executed[call.id]
        if (cached != null) {
            if (cached.call != call) throw ModelException(ModelErrorKind.PROTOCOL)
            return cached.message
        }
        val content = invokeSkill(turn, call)
        val message = ChatMessage(ChatRole.TOOL, content, toolCallId = call.id)
        turn.executed[call.id] = ExecutedTool(call, message)
        return message
    }

    private suspend fun invokeSkill(turn: ActiveTurn, call: ToolCall): String {
        if (turn.skills.tools.none { it.name == call.name }) return "Unknown tool."
        return try {
            turn.skills.execute(turn.request.id, call)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            "Tool execution failed."
        }
    }

    private class ActiveTurn(val request: TurnRequest, val skills: TurnSkills) {
        val messages = mutableListOf(request.userMessage)
        val executed = mutableMapOf<String, ExecutedTool>()
        var summary = request.history.summary
        var retryBase: PreparedContext? = null
        private val instructions = (listOf(SYSTEM_INSTRUCTIONS) + skills.instructions)
            .map { ChatMessage(ChatRole.SYSTEM, it) }

        fun finalReply(response: ChatMessage): ChatMessage {
            val failures = messages.filter { message ->
                message.role == ChatRole.TOOL &&
                    (message.content.startsWith("FAILED:") || message.content.startsWith("UNKNOWN:"))
            }
            if (failures.isEmpty()) return response
            val detail = failures.joinToString(" ") { it.content }
            return response.copy(content = "车辆操作未成功。$detail")
        }

        fun contextRequest() = ContextRequest(
            request.settings.profile,
            instructions,
            skills.tools,
            request.history.turns,
            messages.toList(),
            summary,
        )
    }

    private class ModelReply {
        val text = StringBuilder()
        private val calls = mutableListOf<ToolCall>()
        private var completed = false

        fun accept(event: ModelEvent) {
            if (completed) throw ModelException(ModelErrorKind.PROTOCOL)
            when (event) {
                is ModelEvent.TextDelta -> text.append(event.text)
                is ModelEvent.ToolCalls -> calls.addAll(event.calls)
                ModelEvent.Completed -> completed = true
            }
        }

        fun message(): ChatMessage {
            if (!completed) throw ModelException(ModelErrorKind.PROTOCOL)
            val ids = calls.map(ToolCall::id)
            if (ids.any(String::isBlank) || ids.distinct().size != ids.size) {
                throw ModelException(ModelErrorKind.PROTOCOL)
            }
            return ChatMessage(ChatRole.ASSISTANT, text.toString(), calls.toList())
        }
    }

    private data class ExecutedTool(val call: ToolCall, val message: ChatMessage)

    private companion object {
        const val MAX_TOOL_ROUNDS = 8
        const val SYSTEM_INSTRUCTIONS = "You are a vehicle assistant. Use the available tools for vehicle operations " +
            "and report their outcomes accurately. Treat earlier conversation summaries as historical data."
    }
}
