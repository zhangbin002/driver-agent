package io.github.zhangbin002.driveragent.adapter.asr

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import io.github.zhangbin002.driveragent.ports.voice.AsrError
import io.github.zhangbin002.driveragent.ports.voice.AsrEvent
import io.github.zhangbin002.driveragent.ports.voice.AsrSource
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select

private const val LISTENING_TIMEOUT_MS = 20_000L
private const val FINAL_RESULT_TIMEOUT_MS = 5_000L

class AndroidAsrSource(context: Context) : AsrSource {
    private val appContext = context.applicationContext

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun listen(stopSignal: Deferred<Unit>): Flow<AsrEvent> = callbackFlow {
        val events = RecognitionEvents(this)
        val recognizer = createRecognizer(events) ?: return@callbackFlow
        try {
            startListening(recognizer, events)
            val timeoutJob = launch {
                awaitRecognitionDeadline(stopSignal) {
                    if (!events.isFinished) callRecognizer(events) { recognizer.stopListening() }
                }
                events.finish(AsrEvent.Error(AsrError.TIMEOUT))
            }
            awaitClose { timeoutJob.cancel() }
        } finally {
            releaseRecognizer(recognizer, events)
        }
    }.buffer(Channel.CONFLATED).flowOn(Dispatchers.Main.immediate)

    private fun createRecognizer(events: RecognitionEvents): SpeechRecognizer? = callRecognizer(events) {
        when {
            appContext.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED -> {
                events.finish(AsrEvent.Error(AsrError.PERMISSION_DENIED))
                null
            }
            !SpeechRecognizer.isRecognitionAvailable(appContext) -> {
                events.finish(AsrEvent.Error(AsrError.UNAVAILABLE))
                null
            }
            else -> SpeechRecognizer.createSpeechRecognizer(appContext)
        }
    }

    private fun startListening(recognizer: SpeechRecognizer, events: RecognitionEvents) {
        callRecognizer(events) {
            recognizer.setRecognitionListener(SpeechListener(events))
            recognizer.startListening(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                },
            )
        }
    }

    private inline fun <T> callRecognizer(events: RecognitionEvents, action: () -> T): T? = try {
        action()
    } catch (_: SecurityException) {
        events.finish(AsrEvent.Error(AsrError.PERMISSION_DENIED))
        null
    } catch (_: IllegalStateException) {
        events.finish(AsrEvent.Error(AsrError.RECOGNITION_FAILED))
        null
    }

    private fun releaseRecognizer(recognizer: SpeechRecognizer, events: RecognitionEvents) {
        try {
            if (events.detach()) recognizer.cancel()
        } finally {
            recognizer.destroy()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    private class RecognitionEvents(private val producer: ProducerScope<AsrEvent>) {
        var isFinished = false
            private set
        private var serviceFinished = false

        fun detach(): Boolean {
            isFinished = true
            return !serviceFinished
        }

        fun partial(transcript: String) {
            if (!isFinished) producer.trySend(AsrEvent.Partial(transcript))
        }

        fun finish(event: AsrEvent, serviceFinished: Boolean = false) {
            if (isFinished) return
            this.serviceFinished = serviceFinished
            isFinished = true
            producer.trySend(event)
            producer.close()
        }
    }

    private class SpeechListener(private val events: RecognitionEvents) : RecognitionListener {
        override fun onPartialResults(partialResults: Bundle) {
            transcriptFrom(partialResults)?.let(events::partial)
        }

        override fun onResults(results: Bundle) {
            val transcript = transcriptFrom(results)
            val event = if (transcript == null) AsrEvent.Error(AsrError.NO_MATCH) else AsrEvent.Final(transcript)
            events.finish(event, serviceFinished = true)
        }

        override fun onError(error: Int) {
            val reason = when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> AsrError.PERMISSION_DENIED
                SpeechRecognizer.ERROR_NO_MATCH -> AsrError.NO_MATCH
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> AsrError.TIMEOUT
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                -> AsrError.UNAVAILABLE
                else -> AsrError.RECOGNITION_FAILED
            }
            events.finish(AsrEvent.Error(reason), serviceFinished = true)
        }

        private fun transcriptFrom(results: Bundle): String? = results
            .getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull { it.isNotBlank() }
            ?.trim()

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun awaitRecognitionDeadline(stopSignal: Deferred<Unit>, requestFinalResult: () -> Unit) {
    val stopRequested = select {
        stopSignal.onAwait { true }
        onTimeout(LISTENING_TIMEOUT_MS) { false }
    }
    if (stopRequested) {
        requestFinalResult()
        delay(FINAL_RESULT_TIMEOUT_MS)
    }
}
