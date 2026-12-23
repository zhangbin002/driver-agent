package io.github.zhangbin002.driveragent.runtime.workflow

import io.github.zhangbin002.driveragent.domain.vehicle.CommandKey
import io.github.zhangbin002.driveragent.domain.vehicle.CommandOrigin
import io.github.zhangbin002.driveragent.domain.vehicle.CommandReceipt
import io.github.zhangbin002.driveragent.domain.workflow.StoredWorkflow
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunLog
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunStatus
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStep
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStepLog
import io.github.zhangbin002.driveragent.ports.workflow.WorkflowStore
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
