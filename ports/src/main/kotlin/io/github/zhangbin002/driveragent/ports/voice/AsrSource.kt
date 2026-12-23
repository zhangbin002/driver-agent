package io.github.zhangbin002.driveragent.ports.voice

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.flow.Flow

interface AsrSource {
    /**
     * Each collection starts a new recognition session. Completing [stopSignal] requests
     * a final result. Cancelling collection releases the session and discards its results.
     * The flow emits at most one [AsrEvent.Final] or [AsrEvent.Error] before completing.
     */
    fun listen(stopSignal: Deferred<Unit>): Flow<AsrEvent>
}

sealed interface AsrEvent {
    data class Partial(val text: String) : AsrEvent
    data class Final(val text: String) : AsrEvent
    data class Error(val error: AsrError) : AsrEvent
}

enum class AsrError {
    PERMISSION_DENIED,
    UNAVAILABLE,
    NO_MATCH,
    TIMEOUT,
    RECOGNITION_FAILED,
}
