package io.github.zhangbin002.driveragent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.github.zhangbin002.driveragent.domain.chat.ModelProfile
import io.github.zhangbin002.driveragent.ports.entry.ModelConnectionStatus
import io.github.zhangbin002.driveragent.ports.entry.ModelSettings
import io.github.zhangbin002.driveragent.ports.entry.ModelSettingsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun ModelSettingsScreen(settings: ModelSettings, scope: CoroutineScope) {
    val state by settings.state.collectAsState()
    var url by rememberSaveable(state.profile) { mutableStateOf(state.profile.baseUrl) }
    var model by rememberSaveable(state.profile) { mutableStateOf(state.profile.model) }
    var contextWindow by rememberSaveable(state.profile) { mutableStateOf(state.profile.contextWindow.toString()) }
    var apiKey by remember { mutableStateOf("") }
    val window = contextWindow.toIntOrNull()?.takeIf { it > 0 }
    val profile = window?.let { ModelProfile(url.trim(), model.trim(), it) }
    val canSubmit = !state.busy && profile != null && url.isNotBlank() && model.isNotBlank()

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ModelTextField("API URL", url, !state.busy, KeyboardType.Uri) { url = it }
        ApiKeyField(apiKey, state) { apiKey = it }
        ModelTextField("模型", model, !state.busy) { model = it }
        ModelTextField("上下文窗口（token）", contextWindow, !state.busy, KeyboardType.Number) { contextWindow = it }
        if (window == null) Text("请输入正整数", color = MaterialTheme.colorScheme.error)
        ModelActions(canSubmit, onSave = {
            val submitted = checkNotNull(profile)
            val key = apiKey
            scope.launch {
                settings.save(submitted, key)
                if (settings.state.value.error == null && apiKey == key) apiKey = ""
            }
        }, onTest = {
            val submitted = checkNotNull(profile)
            val key = apiKey
            scope.launch { settings.testConnection(submitted, key) }
        })
        ModelStatus(state)
    }
}

@Composable
private fun ModelTextField(
    label: String,
    value: String,
    enabled: Boolean,
    keyboardType: KeyboardType = KeyboardType.Text,
    onValueChange: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
    )
}

@Composable
private fun ApiKeyField(apiKey: String, state: ModelSettingsState, onValueChange: (String) -> Unit) {
    OutlinedTextField(
        value = apiKey,
        onValueChange = onValueChange,
        label = { Text("API Key") },
        supportingText = { if (state.hasApiKey) Text("留空以使用已保存的 API Key") },
        modifier = Modifier.fillMaxWidth(),
        enabled = !state.busy,
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
    )
}

@Composable
private fun ModelActions(enabled: Boolean, onSave: () -> Unit, onTest: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onSave, enabled = enabled) { Text("保存") }
        OutlinedButton(onClick = onTest, enabled = enabled) { Text("测试连接") }
    }
}

@Composable
private fun ModelStatus(state: ModelSettingsState) {
    if (state.busy) Text("处理中…")
    when (state.connection) {
        ModelConnectionStatus.IDLE -> Unit
        ModelConnectionStatus.PASSED -> Text("连接成功")
        ModelConnectionStatus.FAILED -> Text("连接失败", color = MaterialTheme.colorScheme.error)
    }
    state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}
