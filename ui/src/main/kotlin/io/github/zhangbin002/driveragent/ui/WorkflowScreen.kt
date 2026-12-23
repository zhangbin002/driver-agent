package io.github.zhangbin002.driveragent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunLog
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunStatus
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStepLog
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStepStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
internal fun WorkflowScreen(dependencies: WorkflowUiDependencies, scope: CoroutineScope) {
    val entry = dependencies.entry
    val workflows by entry.workflows.collectAsState(initial = emptyList())
    val logs by entry.runLogs.collectAsState(initial = emptyList())
    val status by entry.status.collectAsState()
    val pending = remember { mutableStateMapOf<String, Boolean>() }
    var toggleError by remember { mutableStateOf<String?>(null) }
    val names = remember(workflows) { workflows.associate { it.definition.id to it.definition.name } }

    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            val summary = if (status.running) "引擎已启动 · ${status.activeWorkflowIds.size} 个工作流运行中" else "引擎已停止"
            Text(summary, style = MaterialTheme.typography.bodyMedium)
        }
        item { WorkflowImport(dependencies.importWorkflow, scope) }
        toggleError?.let { error -> item { Text(error, color = MaterialTheme.colorScheme.error) } }
        if (workflows.isEmpty()) item { Text("尚未导入工作流") }
        items(workflows, key = { "workflow:${it.definition.id}" }) { workflow ->
            val id = workflow.definition.id
            ToggleRow(workflow.definition.name, workflow.enabled, enabled = id !in pending) { enabled ->
                pending[id] = true
                toggleError = null
                scope.launch {
                    try {
                        if (!applyWorkflowToggle { entry.setEnabled(id, enabled) }) {
                            toggleError = "无法更新 ${workflow.definition.name}"
                        }
                    } finally {
                        pending.remove(id)
                    }
                }
            }
        }
        item { Text("运行日志", style = MaterialTheme.typography.titleMedium) }
        if (logs.isEmpty()) item { Text("暂无运行日志") }
        items(logs.sortedByDescending { it.timing.startedAtMillis }, key = { "run:${it.runId}" }) { log ->
            WorkflowLog(log, names[log.workflowId] ?: log.workflowId)
        }
    }
}

@Suppress("TooGenericExceptionCaught") // A port implementation can report persistence failures by throwing.
private suspend fun applyWorkflowToggle(update: suspend () -> Boolean): Boolean = try {
    update()
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    false
}

@Composable
private fun WorkflowLog(log: WorkflowRunLog, name: String) {
    val startedAt = remember(log.timing.startedAtMillis) {
        DateFormat.getDateTimeInstance().format(Date(log.timing.startedAtMillis))
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider()
        Text(
            "$name · v${log.workflowVersion}",
            modifier = Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.titleSmall,
        )
        Text("$startedAt · ${log.status.label}", style = MaterialTheme.typography.bodySmall)
        log.steps.forEach { WorkflowLogStep(it) }
    }
}

@Composable
private fun WorkflowLogStep(step: WorkflowStepLog) {
    Text("${step.stepId} · ${step.status.label}", style = MaterialTheme.typography.bodyMedium)
    val detail = step.detail ?: step.receipt?.detail
    if (!detail.isNullOrBlank()) Text(detail, style = MaterialTheme.typography.bodySmall)
}

private val WorkflowRunStatus.label: String get() = when (this) {
    WorkflowRunStatus.RUNNING -> "运行中"
    WorkflowRunStatus.SUCCEEDED -> "成功"
    WorkflowRunStatus.FAILED -> "失败"
    WorkflowRunStatus.TIMED_OUT -> "超时"
    WorkflowRunStatus.CANCELLED -> "已取消"
}

private val WorkflowStepStatus.label: String get() = when (this) {
    WorkflowStepStatus.SUCCEEDED -> "成功"
    WorkflowStepStatus.FAILED -> "失败"
    WorkflowStepStatus.TIMED_OUT -> "超时"
    WorkflowStepStatus.CANCELLED -> "已取消"
}
