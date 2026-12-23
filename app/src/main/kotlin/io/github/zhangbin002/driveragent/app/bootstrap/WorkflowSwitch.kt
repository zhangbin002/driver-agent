package io.github.zhangbin002.driveragent.app.bootstrap

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class WorkflowSwitch(private val context: Context) {
    private val preferences = context.getSharedPreferences("workflow_lifecycle", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(preferences.getBoolean(ENABLED, false))
    val enabled = state.asStateFlow()
    private val updates = Mutex()

    suspend fun setEnabled(value: Boolean) = updates.withLock {
        withContext(Dispatchers.Main.immediate) {
            if (value == state.value) return@withContext
            persist(value)
            state.value = value
            val request = serviceIntent()
            if (value) context.startForegroundService(request) else context.stopService(request)
        }
    }

    fun resumeIfEnabled() {
        if (state.value) context.startForegroundService(serviceIntent())
    }

    private suspend fun persist(value: Boolean) = withContext(Dispatchers.IO) {
        check(preferences.edit().putBoolean(ENABLED, value).commit()) { "Could not save workflow state" }
    }

    private fun serviceIntent() = Intent(context, WorkflowService::class.java)

    private companion object {
        const val ENABLED = "enabled"
    }
}
