package io.github.zhangbin002.driveragent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.zhangbin002.driveragent.domain.chat.ChatMessage
import io.github.zhangbin002.driveragent.domain.chat.ChatRole
import io.github.zhangbin002.driveragent.ports.entry.ChatTurnState
import io.github.zhangbin002.driveragent.ports.entry.ChatTurnStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

@Composable
internal fun ChatScreen(dependencies: DriverAgentUiDependencies, scope: CoroutineScope) {
    val session = dependencies.chatSession
    val messages by session.messages.collectAsState()
    val turn by session.turnState.collectAsState()
    var text by rememberSaveable { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    val running = sending || turn.status == ChatTurnStatus.RUNNING

    Column(Modifier.imePadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChatHistory(messages, turn, Modifier.weight(1f))
        TurnStatus(turn)
        VoiceControls(dependencies.systemVoiceInput, dependencies.simulatedVoiceInput) { draft ->
            text = listOf(text, draft).filter(String::isNotBlank).joinToString(" ")
        }
        ChatComposer(text, { text = it }, running, session::cancelTurn) {
            val submitted = text.trim()
            if (sending || submitted.isEmpty()) return@ChatComposer
            sending = true
            text = ""
            scope.launch {
                try {
                    session.sendText(submitted)
                } finally {
                    sending = false
                }
            }
        }
    }
}

@Composable
private fun ChatHistory(messages: List<ChatMessage>, turn: ChatTurnState, modifier: Modifier) {
    val visible = remember(messages) {
        messages.filter { it.role != ChatRole.SYSTEM && it.content.isNotBlank() }.asReversed()
    }
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        reverseLayout = true,
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Top),
    ) {
        if (turn.status == ChatTurnStatus.RUNNING && turn.assistantDraft.isNotBlank()) {
            item { ChatBubble(ChatRole.ASSISTANT, turn.assistantDraft) }
        }
        items(visible) { message -> ChatBubble(message.role, message.content) }
        if (visible.isEmpty() && turn.status == ChatTurnStatus.IDLE) {
            item { Text("发送消息开始对话", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun ChatBubble(role: ChatRole, content: String) {
    val label = when (role) {
        ChatRole.USER -> "你"
        ChatRole.ASSISTANT -> "助手"
        ChatRole.TOOL -> "命令结果"
        ChatRole.SYSTEM -> "系统"
    }
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = if (role == ChatRole.USER) colors.primaryContainer else colors.surfaceVariant,
    ) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(content, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
private fun TurnStatus(turn: ChatTurnState) {
    val status = when (turn.status) {
        ChatTurnStatus.RUNNING -> turn.toolName?.let { "正在执行命令 $it" } ?: "正在生成回复…"
        ChatTurnStatus.CANCELLED -> "已停止回复"
        ChatTurnStatus.FAILED -> "回复失败"
        ChatTurnStatus.IDLE, ChatTurnStatus.COMPLETED -> null
    }
    status?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
    turn.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
}

@Composable
private fun ChatComposer(
    text: String,
    onTextChange: (String) -> Unit,
    running: Boolean,
    onCancel: () -> Unit,
    onSend: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OutlinedTextField(
            value = text,
            onValueChange = onTextChange,
            label = { Text("消息") },
            modifier = Modifier.weight(1f),
            maxLines = 4,
        )
        if (running) {
            Button(onClick = onCancel) { Text("停止") }
        } else {
            Button(onClick = onSend, enabled = text.isNotBlank()) { Text("发送") }
        }
    }
}
