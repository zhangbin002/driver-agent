package com.driveragent.vehicle.ports.workflow

import com.driveragent.vehicle.domain.workflow.StoredWorkflow
import com.driveragent.vehicle.domain.workflow.WorkflowEngineStatus
import com.driveragent.vehicle.domain.workflow.WorkflowRunLog
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface WorkflowEntry {
    val workflows: Flow<List<StoredWorkflow>>
    val runLogs: Flow<List<WorkflowRunLog>>
    val status: StateFlow<WorkflowEngineStatus>

    suspend fun setEnabled(workflowId: String, enabled: Boolean): Boolean
    suspend fun importDefinition(json: String): String?
}
