package io.github.zhangbin002.driveragent.application.voice

import io.github.zhangbin002.driveragent.ports.voice.AsrError
import io.github.zhangbin002.driveragent.ports.voice.AsrEvent
import io.github.zhangbin002.driveragent.ports.voice.AsrSource
import io.github.zhangbin002.driveragent.ports.voice.VoiceInput
import io.github.zhangbin002.driveragent.ports.voice.VoiceState
import io.github.zhangbin002.driveragent.ports.voice.VoiceStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class VoiceInputUseCase(
    private val source: AsrSource,
    private val scope: CoroutineScope,
) : VoiceInput {
    private val stateLock = Any()
    private val recognitionMutex = Mutex()
    private val mutableState = MutableStateFlow(VoiceState())
    override val state: StateFlow<VoiceState> = mutableState.asStateFlow()
    private var activeSession: Session? = null

    override fun start() {
        val session = synchronized(stateLock) {
            if (activeSession != null || !scope.isActive) return
            Session(mutableState.value.draft).also { newSession ->
                newSession.job = scope.launch(start = CoroutineStart.LAZY) { recognize(newSession) }
                activeSession = newSession
                mutableState.value = VoiceState(draft = newSession.previousDraft, status = VoiceStatus.LISTENING)
            }
        }
        session.job.invokeOnCompletion { finish(session, VoiceState(draft = session.previousDraft)) }
        session.job.start()
    }

    override fun stop() {
        val session = synchronized(stateLock) {
            val current = activeSession ?: return
            if (mutableState.value.status != VoiceStatus.LISTENING) return
            mutableState.value = mutableState.value.copy(status = VoiceStatus.PROCESSING)
            current
        }
        session.stopSignal.complete(Unit)
    }

    override fun cancel() = reset(clear = false)

    override fun clear() = reset(clear = true)

    private fun reset(clear: Boolean) {
        val session = synchronized(stateLock) {
            val current = activeSession
            if (current == null && !clear) return
            activeSession = null
            mutableState.value = VoiceState(draft = if (clear) "" else current?.previousDraft.orEmpty())
            current
        }
        session?.job?.cancel()
    }

    private suspend fun recognize(session: Session) = recognitionMutex.withLock {
        val terminal = flow { emitAll(source.listen(session.stopSignal)) }
            .catch { emit(AsrEvent.Error(AsrError.RECOGNITION_FAILED)) }
            .firstOrNull { event ->
                if (event is AsrEvent.Partial) updateDraft(session, event.text)
                event !is AsrEvent.Partial
            }
        finish(session, finalState(session.previousDraft, terminal))
    }

    private fun finalState(previousDraft: String, event: AsrEvent?): VoiceState = when (event) {
        is AsrEvent.Final -> VoiceState(draft = event.text)
        is AsrEvent.Error -> VoiceState(draft = previousDraft, error = event.error)
        else -> VoiceState(draft = previousDraft, error = AsrError.NO_MATCH)
    }

    private fun updateDraft(session: Session, draft: String) {
        synchronized(stateLock) {
            if (activeSession === session) mutableState.value = mutableState.value.copy(draft = draft)
        }
    }

    private fun finish(session: Session, finalState: VoiceState) {
        synchronized(stateLock) {
            if (activeSession === session) {
                activeSession = null
                mutableState.value = finalState
            }
        }
    }

    private class Session(val previousDraft: String) {
        val stopSignal = CompletableDeferred<Unit>()
        lateinit var job: Job
    }
}
