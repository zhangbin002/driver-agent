package io.github.zhangbin002.driveragent.ports.workflow

import io.github.zhangbin002.driveragent.domain.workflow.StoredWorkflow
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowEngineStatus
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunLog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface WorkflowEntry {
    val workflows: Flow<List<StoredWorkflow>>
    val runLogs: Flow<List<WorkflowRunLog>>
    val status: StateFlow<WorkflowEngineStatus>

    suspend fun setEnabled(workflowId: String, enabled: Boolean): Boolean
    suspend fun importDefinition(json: String): String?
}
