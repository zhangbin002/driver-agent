package io.github.zhangbin002.driveragent.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.zhangbin002.driveragent.ports.voice.AsrError
import io.github.zhangbin002.driveragent.ports.voice.VoiceInput
import io.github.zhangbin002.driveragent.ports.voice.VoiceState
import io.github.zhangbin002.driveragent.ports.voice.VoiceStatus

@Composable
internal fun VoiceControls(system: VoiceInput, simulated: VoiceInput, onUseDraft: (String) -> Unit) {
    val systemState by system.state.collectAsState()
    val simulatedState by simulated.state.collectAsState()
    var permissionDenied by rememberSaveable { mutableStateOf(false) }
    val startSystem = rememberSystemVoiceStart(system) { permissionDenied = it }
    val idle = systemState.status == VoiceStatus.IDLE && simulatedState.status == VoiceStatus.IDLE
    DisposableEffect(system, simulated) {
        onDispose {
            system.cancel()
            simulated.cancel()
        }
    }

    Column {
        if (idle) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = startSystem) { Text("系统语音") }
                TextButton(onClick = simulated::start) { Text("模拟语音") }
            }
        }
        VoiceSession("系统语音", system, systemState, onUseDraft)
        VoiceSession("模拟语音", simulated, simulatedState, onUseDraft)
        if (permissionDenied) Text("麦克风权限未授予", color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun rememberSystemVoiceStart(system: VoiceInput, onPermissionDenied: (Boolean) -> Unit): () -> Unit {
    val context = LocalContext.current
    val permission = Manifest.permission.RECORD_AUDIO
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onPermissionDenied(!granted)
        if (granted) system.start()
    }
    return {
        if (context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
            onPermissionDenied(false)
            system.start()
        } else {
            launcher.launch(permission)
        }
    }
}

@Composable
private fun VoiceSession(label: String, input: VoiceInput, state: VoiceState, onUseDraft: (String) -> Unit) {
    if (state.status != VoiceStatus.IDLE) {
        val status = if (state.status == VoiceStatus.LISTENING) "正在聆听" else "正在识别"
        Text("$label · $status", style = MaterialTheme.typography.labelMedium)
    }
    if (state.draft.isNotBlank()) Text(state.draft, maxLines = 2, overflow = TextOverflow.Ellipsis)
    state.error?.let { Text("$label · ${voiceError(it)}", color = MaterialTheme.colorScheme.error) }
    VoiceActions(input, state, onUseDraft)
}

@Composable
private fun VoiceActions(input: VoiceInput, state: VoiceState, onUseDraft: (String) -> Unit) {
    when (state.status) {
        VoiceStatus.LISTENING, VoiceStatus.PROCESSING -> Row {
            TextButton(onClick = input::stop, enabled = state.status == VoiceStatus.LISTENING) { Text("结束录音") }
            TextButton(onClick = input::cancel) { Text("取消语音") }
        }
        VoiceStatus.IDLE -> if (state.draft.isNotBlank()) {
            Row {
                TextButton(onClick = {
                    onUseDraft(state.draft)
                    input.clear()
                }) { Text("使用识别文本") }
                TextButton(onClick = input::clear) { Text("清除") }
            }
        }
    }
}

private fun voiceError(error: AsrError): String = when (error) {
    AsrError.PERMISSION_DENIED -> "麦克风权限未授予"
    AsrError.UNAVAILABLE -> "当前设备无法使用语音识别"
    AsrError.NO_MATCH -> "未识别到语音"
    AsrError.TIMEOUT -> "语音识别已超时"
    AsrError.RECOGNITION_FAILED -> "语音识别失败"
}
