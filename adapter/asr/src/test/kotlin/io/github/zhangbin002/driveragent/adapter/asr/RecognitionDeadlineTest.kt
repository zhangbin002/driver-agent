package io.github.zhangbin002.driveragent.adapter.asr

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecognitionDeadlineTest {
    @Test
    fun stoppingJustBeforeListeningTimeoutAllowsFullFinalResultWindow() = runTest {
        val stopSignal = CompletableDeferred<Unit>()
        var stopCalls = 0
        val deadline = async { awaitRecognitionDeadline(stopSignal) { stopCalls++ } }

        advanceTimeBy(19_999)
        stopSignal.complete(Unit)
        runCurrent()
        assertEquals(1, stopCalls)

        advanceTimeBy(4_999)
        runCurrent()
        assertFalse(deadline.isCompleted)
        advanceTimeBy(1)
        runCurrent()
        assertTrue(deadline.isCompleted)
    }

    @Test
    fun listeningExpiresWithoutRequestingFinalResult() = runTest {
        val stopSignal = CompletableDeferred<Unit>()
        var stopCalls = 0
        val deadline = async { awaitRecognitionDeadline(stopSignal) { stopCalls++ } }

        advanceTimeBy(20_000)
        runCurrent()
        assertTrue(deadline.isCompleted)
        assertEquals(0, stopCalls)
    }

    @Test
    fun cancellingFinalWaitDoesNotWaitForTheDeadline() = runTest {
        val stopSignal = CompletableDeferred(Unit)
        var stopCalls = 0
        val deadline = async { awaitRecognitionDeadline(stopSignal) { stopCalls++ } }
        runCurrent()

        deadline.cancelAndJoin()
        assertEquals(1, stopCalls)
        assertTrue(deadline.isCancelled)
        assertEquals(0L, testScheduler.currentTime)
    }
}
