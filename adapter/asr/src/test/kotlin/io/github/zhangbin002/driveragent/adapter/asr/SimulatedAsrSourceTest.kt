package io.github.zhangbin002.driveragent.adapter.asr

import io.github.zhangbin002.driveragent.ports.voice.AsrError
import io.github.zhangbin002.driveragent.ports.voice.AsrEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SimulatedAsrSourceTest {
    @Test
    fun emitsTheProvidedTranscriptAfterStop() = runBlocking {
        withTimeout(TEST_TIMEOUT_MS) {
            val stop = CompletableDeferred<Unit>()
            val events = Channel<AsrEvent>(Channel.UNLIMITED)
            val source = SimulatedAsrSource("  打开空调  ")
            val session = launch { source.listen(stop).collect { events.send(it) } }

            assertEquals(AsrEvent.Partial("打"), events.receive())
            assertTrue(events.tryReceive().isFailure)
            stop.complete(Unit)
            assertEquals(AsrEvent.Final("打开空调"), events.receive())
            session.join()
        }
    }

    @Test
    fun cancellationDiscardsTheFinalTranscript() = runBlocking {
        withTimeout(TEST_TIMEOUT_MS) {
            val stop = CompletableDeferred<Unit>()
            val events = Channel<AsrEvent>(Channel.UNLIMITED)
            val source = SimulatedAsrSource("lights")
            val session = launch { source.listen(stop).collect { events.send(it) } }

            assertEquals(AsrEvent.Partial("l"), events.receive())
            session.cancelAndJoin()
            stop.complete(Unit)
            assertTrue(events.tryReceive().isFailure)
        }
    }

    @Test
    fun emptyTranscriptProducesNoMatch() = runBlocking {
        withTimeout(TEST_TIMEOUT_MS) {
            val events = SimulatedAsrSource(" ").listen(CompletableDeferred()).toList()
            assertEquals(listOf(AsrEvent.Error(AsrError.NO_MATCH)), events)
        }
    }

    private companion object {
        const val TEST_TIMEOUT_MS = 2_000L
    }
}
