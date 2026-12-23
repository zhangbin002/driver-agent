package io.github.zhangbin002.driveragent.ports.voice

import kotlinx.coroutines.flow.StateFlow

interface VoiceInput {
    val state: StateFlow<VoiceState>

    /** Starts one recognition session. The caller handles runtime permission. */
    fun start()

    /** Requests final recognition results while keeping the session active. */
    fun stop()

    /** Discards an active session and restores the previous draft. */
    fun cancel()

    /** Cancels recognition and clears the draft and error. */
    fun clear()
}

data class VoiceState(
    val draft: String = "",
    val status: VoiceStatus = VoiceStatus.IDLE,
    val error: AsrError? = null,
)

enum class VoiceStatus {
    IDLE,
    LISTENING,
    PROCESSING,
}
