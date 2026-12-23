package io.github.zhangbin002.driveragent.adapter.asr

import io.github.zhangbin002.driveragent.ports.voice.AsrError
import io.github.zhangbin002.driveragent.ports.voice.AsrEvent
import io.github.zhangbin002.driveragent.ports.voice.AsrSource
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

class SimulatedAsrSource(transcript: String) : AsrSource {
    private val transcript = transcript.trim()

    override fun listen(stopSignal: Deferred<Unit>): Flow<AsrEvent> = flow {
        if (transcript.isEmpty()) {
            emit(AsrEvent.Error(AsrError.NO_MATCH))
            return@flow
        }
        emit(AsrEvent.Partial(transcript.substring(0, transcript.offsetByCodePoints(0, 1))))
        stopSignal.await()
        emit(AsrEvent.Final(transcript))
    }
}
