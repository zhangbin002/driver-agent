package io.github.zhangbin002.driveragent.application.chat

import io.github.zhangbin002.driveragent.domain.chat.ChatMessage
import io.github.zhangbin002.driveragent.domain.chat.ChatRole
import io.github.zhangbin002.driveragent.ports.entry.ChatSession
import io.github.zhangbin002.driveragent.ports.entry.ChatTurnState
import io.github.zhangbin002.driveragent.ports.entry.ChatTurnStatus
import io.github.zhangbin002.driveragent.ports.model.ModelException
import io.github.zhangbin002.driveragent.ports.storage.ChatStore
import io.github.zhangbin002.driveragent.ports.storage.ModelSettingsStore
import io.github.zhangbin002.driveragent.runtime.agent.ChatEvent
import io.github.zhangbin002.driveragent.runtime.agent.ConversationAgent
import io.github.zhangbin002.driveragent.runtime.agent.TurnRequest
import io.github.zhangbin002.driveragent.runtime.context.ContextTooLarge
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class ChatSessionUseCase(
    private val agent: ConversationAgent,
    private val chatStore: ChatStore,
    private val settingsStore: ModelSettingsStore,
) : ChatSession {
    private val mutableMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    private val mutableTurnState = MutableStateFlow(ChatTurnState())
    private val active = AtomicReference<Job?>(null)
    private val session = Mutex()

    override val messages = mutableMessages.asStateFlow()
    override val turnState = mutableTurnState.asStateFlow()

    override suspend fun load() = session.withLock {
        try {
            mutableMessages.value = chatStore.load().turns.flatMap { it.messages }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            mutableTurnState.value = ChatTurnState(ChatTurnStatus.FAILED, error = "Chat history could not be loaded.")
        }
    }

    override suspend fun sendText(text: String): Unit = coroutineScope {
        if (text.isBlank()) return@coroutineScope
        val job = launch(start = CoroutineStart.LAZY) { session.withLock { sendTurn(text) } }
        if (!active.compareAndSet(null, job)) {
            job.cancel()
            return@coroutineScope
        }
        job.invokeOnCompletion { active.compareAndSet(job, null) }
        job.start()
        job.join()
    }

    override fun cancelTurn() {
        active.get()?.cancel()
    }

    @Suppress("TooGenericExceptionCaught") // The session also contains storage and skill adapter failures.
    private suspend fun sendTurn(text: String) {
        mutableTurnState.value = ChatTurnState(ChatTurnStatus.RUNNING)
        val turnId = UUID.randomUUID().toString()
        val events = TurnEvents(turnId)
        try {
            val settings = settingsStore.load()?.takeIf { it.apiKey.isNotBlank() }
            val history = chatStore.load()
            mutableMessages.value = history.turns.flatMap { it.messages }
            val user = ChatMessage(ChatRole.USER, text)
            append(turnId, listOf(user))
            val request = TurnRequest(turnId, user, history, settings ?: throw MissingModelSettings())
            agent.run(request).collect { events.accept(it) }
            mutableTurnState.value = ChatTurnState(ChatTurnStatus.COMPLETED)
        } catch (cancelled: CancellationException) {
            finishInterrupted(events, ChatTurnStatus.CANCELLED)
            throw cancelled
        } catch (failure: Exception) {
            finishInterrupted(events, ChatTurnStatus.FAILED, errorText(failure))
        }
    }

    private suspend fun finishInterrupted(events: TurnEvents, status: ChatTurnStatus, error: String? = null) {
        val message = try {
            events.finishToolBatch()
            error
        } catch (_: Exception) {
            "The interrupted tool results could not be saved."
        }
        mutableTurnState.value = mutableTurnState.value.copy(status = status, toolName = null, error = message)
    }

    private suspend fun append(turnId: String, group: List<ChatMessage>) = withContext(NonCancellable) {
        chatStore.append(turnId, group)
        mutableMessages.value += group
    }

    private fun errorText(failure: Exception): String = when (failure) {
        is ModelException, is ContextTooLarge, is MissingModelSettings -> failure.message.orEmpty()
        else -> "The turn could not be completed."
    }

    private inner class TurnEvents(private val turnId: String) {
        private var assistant: ChatMessage? = null
        private val results = mutableListOf<ChatMessage>()

        suspend fun accept(event: ChatEvent) {
            when (event) {
                is ChatEvent.Draft -> draft(event.text)
                is ChatEvent.Summary -> chatStore.saveSummary(event.value)
                is ChatEvent.ToolBatch -> assistant = event.message
                is ChatEvent.ToolStarted -> {
                    mutableTurnState.value = mutableTurnState.value.copy(toolName = event.call.name)
                }
                is ChatEvent.ToolResult -> acceptResult(event.message)
                is ChatEvent.Reply -> append(turnId, listOf(event.message))
            }
        }

        private fun draft(text: String) {
            mutableTurnState.value = mutableTurnState.value.copy(assistantDraft = text, toolName = null)
        }

        private suspend fun acceptResult(result: ChatMessage) {
            results.add(result)
            val batch = checkNotNull(assistant)
            if (results.size == batch.toolCalls.size) finishToolBatch()
        }

        suspend fun finishToolBatch() {
            val batch = assistant ?: return
            val remaining = batch.toolCalls.drop(results.size).map { call ->
                ChatMessage(ChatRole.TOOL, INTERRUPTED_TOOL, toolCallId = call.id)
            }
            val group = listOf(batch) + results + remaining
            assistant = null
            results.clear()
            append(turnId, group)
        }
    }

    private class MissingModelSettings : RuntimeException("Set up the model and API key in settings before sending.")

    private companion object {
        const val INTERRUPTED_TOOL = "Tool result unavailable because the turn was interrupted. " +
            "Verify vehicle state before retrying."
    }
}
