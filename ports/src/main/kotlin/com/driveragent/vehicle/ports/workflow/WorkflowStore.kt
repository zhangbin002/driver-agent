package com.driveragent.vehicle.ports.workflow

import com.driveragent.vehicle.domain.workflow.StoredWorkflow
import com.driveragent.vehicle.domain.workflow.WorkflowRunLog
import kotlinx.coroutines.flow.Flow

interface WorkflowStore {
    val workflows: Flow<List<StoredWorkflow>>
    val runLogs: Flow<List<WorkflowRunLog>>

    suspend fun saveWorkflow(workflow: StoredWorkflow)
    suspend fun setEnabled(workflowId: String, enabled: Boolean): Boolean

    /** Inserts or updates a run by its run ID. */
    suspend fun saveRunLog(log: WorkflowRunLog)
}
