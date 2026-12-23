package com.driveragent.vehicle.runtime.workflow

import com.driveragent.vehicle.domain.vehicle.CommandKey
import com.driveragent.vehicle.domain.vehicle.CommandOrigin
import com.driveragent.vehicle.domain.vehicle.CommandReceipt
import com.driveragent.vehicle.domain.workflow.StoredWorkflow
import com.driveragent.vehicle.domain.workflow.WorkflowRunLog
import com.driveragent.vehicle.domain.workflow.WorkflowRunStatus
import com.driveragent.vehicle.domain.workflow.WorkflowStep
import com.driveragent.vehicle.domain.workflow.WorkflowStepLog
import com.driveragent.vehicle.ports.workflow.WorkflowStore
import kotlinx.coroutines.flow.first

internal class WorkflowRunRecovery(
    private val store: WorkflowStore,
    private val findReceipt: suspend (CommandKey) -> CommandReceipt?,
    private val nowMillis: () -> Long,
) {
    suspend fun recover(definitions: List<StoredWorkflow>) {
        for (log in store.runLogs.first()) {
            if (log.status == WorkflowRunStatus.RUNNING) {
                val timing = log.timing.copy(finishedAtMillis = nowMillis(), interrupted = true)
                val steps = log.steps + recoverCommandSteps(log, definitions)
                store.saveRunLog(log.copy(timing = timing, status = WorkflowRunStatus.CANCELLED, steps = steps))
            }
        }
    }

    private suspend fun recoverCommandSteps(
        log: WorkflowRunLog,
        definitions: List<StoredWorkflow>,
    ): List<WorkflowStepLog> {
        val definition = definitions.firstOrNull {
            it.definition.id == log.workflowId && it.definition.version == log.workflowVersion
        }?.definition ?: return emptyList()
        val logged = log.steps.map { it.stepId }.toSet()
        return definition.steps.filterIsInstance<WorkflowStep.Command>().filterNot { it.id in logged }.mapNotNull {
            val receipt = findReceipt(CommandKey(CommandOrigin.WORKFLOW, log.runId, it.id))
            receipt?.let { result -> workflowCommandLog(it.id, result) }
        }
    }
}
