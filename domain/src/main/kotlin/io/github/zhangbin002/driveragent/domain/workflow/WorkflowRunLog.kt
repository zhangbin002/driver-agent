package io.github.zhangbin002.driveragent.domain.workflow

import io.github.zhangbin002.driveragent.domain.vehicle.CommandReceipt

data class WorkflowEngineStatus(
    val running: Boolean = false,
    val activeWorkflowIds: Set<String> = emptySet(),
)

enum class WorkflowRunStatus { RUNNING, SUCCEEDED, FAILED, TIMED_OUT, CANCELLED }

enum class WorkflowStepStatus { SUCCEEDED, FAILED, TIMED_OUT, CANCELLED }

data class WorkflowRunTiming(
    val startedAtMillis: Long,
    val finishedAtMillis: Long? = null,
    val interrupted: Boolean = false,
)

data class WorkflowStepLog(
    val stepId: String,
    val status: WorkflowStepStatus,
    val receipt: CommandReceipt? = null,
    val detail: String? = null,
)

data class WorkflowRunLog(
    val runId: String,
    val workflowId: String,
    val workflowVersion: Int,
    val timing: WorkflowRunTiming,
    val status: WorkflowRunStatus,
    val steps: List<WorkflowStepLog> = emptyList(),
)
