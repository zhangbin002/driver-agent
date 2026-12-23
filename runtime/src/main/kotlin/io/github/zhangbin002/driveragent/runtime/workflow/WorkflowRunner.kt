package io.github.zhangbin002.driveragent.runtime.workflow

import io.github.zhangbin002.driveragent.domain.vehicle.CommandKey
import io.github.zhangbin002.driveragent.domain.vehicle.CommandOrigin
import io.github.zhangbin002.driveragent.domain.vehicle.CommandReceipt
import io.github.zhangbin002.driveragent.domain.vehicle.CommandRequest
import io.github.zhangbin002.driveragent.domain.vehicle.CommandStatus
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleSnapshot
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowDefinition
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunLog
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunStatus
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunTiming
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStep
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStepLog
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStepStatus
import io.github.zhangbin002.driveragent.ports.workflow.WorkflowStore
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

internal class WorkflowRunner(
    private val store: WorkflowStore,
    private val snapshots: StateFlow<VehicleSnapshot?>,
    private val submit: suspend (CommandRequest, suspend () -> Boolean) -> CommandReceipt,
    private val nowMillis: () -> Long,
    private val freshnessMillis: Long,
) {
    suspend fun run(definition: WorkflowDefinition, control: WorkflowRunControl) {
        var log = WorkflowRunLog(
            runId = UUID.randomUUID().toString(),
            workflowId = definition.id,
            workflowVersion = definition.version,
            timing = WorkflowRunTiming(nowMillis()),
            status = WorkflowRunStatus.RUNNING,
        )
        var outcome = WorkflowRunStatus.CANCELLED
        try {
            store.saveRunLog(log)
            for (step in definition.steps) {
                val stepLog = execute(step, log.runId, control)
                log = log.copy(steps = log.steps + stepLog)
                store.saveRunLog(log)
                if (stepLog.status != WorkflowStepStatus.SUCCEEDED) break
            }
            outcome = runStatus(log.steps.last().status, control.isStopping)
        } finally {
            withContext(NonCancellable) {
                store.saveRunLog(log.copy(timing = log.timing.copy(finishedAtMillis = nowMillis()), status = outcome))
            }
        }
    }

    private suspend fun execute(
        step: WorkflowStep,
        runId: String,
        control: WorkflowRunControl,
    ): WorkflowStepLog {
        return runCatching {
            if (!control.isAllowed()) return WorkflowStepLog(step.id, WorkflowStepStatus.CANCELLED)
            when (step) {
                is WorkflowStep.Command -> command(step, runId, control)
                is WorkflowStep.WaitState -> waitForState(step, control)
                is WorkflowStep.Check -> checkState(step)
            }
        }.getOrElse { failure ->
            if (failure is CancellationException || failure is Error) throw failure
            WorkflowStepLog(step.id, WorkflowStepStatus.FAILED, detail = failure.message)
        }
    }

    private suspend fun command(
        step: WorkflowStep.Command,
        runId: String,
        control: WorkflowRunControl,
    ): WorkflowStepLog {
        val request = CommandRequest(CommandKey(CommandOrigin.WORKFLOW, runId, step.id), step.command)
        return workflowCommandLog(step.id, submit(request, control::canDispatch))
    }

    private fun checkState(step: WorkflowStep.Check): WorkflowStepLog {
        val matches = snapshots.value?.let { step.condition.matches(it, nowMillis(), freshnessMillis) }
        return if (matches == true) WorkflowStepLog(step.id, WorkflowStepStatus.SUCCEEDED)
        else WorkflowStepLog(step.id, WorkflowStepStatus.FAILED, detail = "Check condition did not match fresh state")
    }

    private suspend fun waitForState(step: WorkflowStep.WaitState, control: WorkflowRunControl): WorkflowStepLog {
        val startingVersion = snapshots.value?.version ?: Long.MIN_VALUE
        val status = withTimeoutOrNull(step.timeoutMillis) {
            combine(snapshots, control.stopping) { snapshot, stopping ->
                waitOutcome(snapshot, startingVersion, stopping, step)
            }.first { it != null }
        } ?: WorkflowStepStatus.TIMED_OUT
        val finalStatus = if (control.isAllowed()) status else WorkflowStepStatus.CANCELLED
        return WorkflowStepLog(step.id, finalStatus)
    }

    private fun waitOutcome(
        snapshot: VehicleSnapshot?,
        startingVersion: Long,
        stopping: Boolean,
        step: WorkflowStep.WaitState,
    ): WorkflowStepStatus? = when {
        stopping -> WorkflowStepStatus.CANCELLED
        snapshot == null || snapshot.version <= startingVersion -> null
        step.condition.matches(snapshot, nowMillis(), freshnessMillis) == true -> WorkflowStepStatus.SUCCEEDED
        else -> null
    }

    private fun runStatus(lastStep: WorkflowStepStatus, stopping: Boolean): WorkflowRunStatus = when {
        stopping || lastStep == WorkflowStepStatus.CANCELLED -> WorkflowRunStatus.CANCELLED
        lastStep == WorkflowStepStatus.FAILED -> WorkflowRunStatus.FAILED
        lastStep == WorkflowStepStatus.TIMED_OUT -> WorkflowRunStatus.TIMED_OUT
        else -> WorkflowRunStatus.SUCCEEDED
    }
}

internal fun workflowCommandLog(stepId: String, receipt: CommandReceipt): WorkflowStepLog {
    val status = when (receipt.status) {
        CommandStatus.SUCCEEDED -> WorkflowStepStatus.SUCCEEDED
        CommandStatus.CANCELLED -> WorkflowStepStatus.CANCELLED
        else -> WorkflowStepStatus.FAILED
    }
    return WorkflowStepLog(stepId, status, receipt)
}
