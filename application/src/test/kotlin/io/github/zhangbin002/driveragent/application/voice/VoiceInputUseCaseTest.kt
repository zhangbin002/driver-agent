package io.github.zhangbin002.driveragent.application.voice

import io.github.zhangbin002.driveragent.ports.voice.AsrError
import io.github.zhangbin002.driveragent.ports.voice.AsrEvent
import io.github.zhangbin002.driveragent.ports.voice.AsrSource
import io.github.zhangbin002.driveragent.ports.voice.VoiceState
import io.github.zhangbin002.driveragent.ports.voice.VoiceStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceInputUseCaseTest {
    @Test
    fun stopKeepsCollectingUntilTheFinalTranscript() = runBlocking {
        withTimeout(TEST_TIMEOUT_MS) {
            val source = ControlledSource()
            val input = VoiceInputUseCase(source, this)
            input.start()
            val session = source.sessions.receive()
            input.start()
            session.events.send(AsrEvent.Partial("turn"))
            assertEquals(VoiceStatus.LISTENING, input.state.first { it.draft == "turn" }.status)

            input.stop()
            session.stopSignal.await()
            assertEquals(VoiceState(draft = "turn", status = VoiceStatus.PROCESSING), input.state.value)
            session.events.send(AsrEvent.Final("turn on the lights"))
            assertEquals(VoiceState(draft = "turn on the lights"), input.state.first { it.status == VoiceStatus.IDLE })
            session.closed.await()
            assertEquals(1, source.openedSessions)
        }
    }

    @Test
    fun cancelRestoresPreviousDraftAndReleasesRecognitionBeforeRestart() = runBlocking {
        withTimeout(TEST_TIMEOUT_MS) {
            val source = ControlledSource()
            val input = VoiceInputUseCase(source, this)
            setDraft(input, source, "saved")
            input.start()
            val session = source.sessions.receive()
            session.events.send(AsrEvent.Partial("discard"))
            input.state.first { it.draft == "discard" }

            input.cancel()
            assertEquals(VoiceState(draft = "saved"), input.state.value)
            input.start()
            val restarted = source.sessions.receive()
            assertEquals(true, session.closed.isCompleted)
            input.clear()
            assertEquals(VoiceState(), input.state.value)
            restarted.closed.await()
        }
    }

    @Test
    fun errorRestoresPreviousDraftAndClearResetsError() = runBlocking {
        withTimeout(TEST_TIMEOUT_MS) {
            val source = ControlledSource()
            val input = VoiceInputUseCase(source, this)
            setDraft(input, source, "saved")
            input.start()
            val session = source.sessions.receive()
            session.events.send(AsrEvent.Partial("discard"))
            session.events.send(AsrEvent.Error(AsrError.TIMEOUT))

            val failed = input.state.first { it.error != null }
            assertEquals(VoiceState(draft = "saved", error = AsrError.TIMEOUT), failed)
            input.clear()
            assertEquals(VoiceState(), input.state.value)
        }
    }

    @Test
    fun cancellingOwnerScopeReleasesRecognitionAndResetsState() = runBlocking {
        withTimeout(TEST_TIMEOUT_MS) {
            val source = ControlledSource()
            val owner = Job(coroutineContext[Job])
            val input = VoiceInputUseCase(source, CoroutineScope(coroutineContext + owner))
            input.start()
            val session = source.sessions.receive()
            session.events.send(AsrEvent.Partial("discard"))
            input.state.first { it.draft == "discard" }

            owner.cancel()
            owner.join()
            assertEquals(true, session.closed.isCompleted)
            assertEquals(VoiceState(), input.state.value)
        }
    }

    private suspend fun setDraft(input: VoiceInputUseCase, source: ControlledSource, draft: String) {
        input.start()
        source.sessions.receive().events.send(AsrEvent.Final(draft))
        input.state.first { it.draft == draft }
    }

    private class ControlledSource : AsrSource {
        val sessions = Channel<Session>(Channel.UNLIMITED)
        var openedSessions = 0
            private set

        override fun listen(stopSignal: Deferred<Unit>): Flow<AsrEvent> = flow {
            val session = Session(stopSignal)
            openedSessions++
            try {
                sessions.send(session)
                for (event in session.events) emit(event)
            } finally {
                session.closed.complete(Unit)
            }
        }
    }

    private class Session(val stopSignal: Deferred<Unit>) {
        val events = Channel<AsrEvent>(Channel.UNLIMITED)
        val closed = CompletableDeferred<Unit>()
    }

    private companion object {
        const val TEST_TIMEOUT_MS = 2_000L
    }
}
