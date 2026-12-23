package io.github.zhangbin002.driveragent.runtime.workflow

import io.github.zhangbin002.driveragent.domain.vehicle.CommandReceipt
import io.github.zhangbin002.driveragent.domain.vehicle.CommandStatus
import io.github.zhangbin002.driveragent.domain.workflow.StoredWorkflow
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunLog
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunStatus
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunTiming
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStepLog
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStepStatus
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkflowRevocationTest {
    @Test
    fun disableStopsAwaitingSteps() = runBlocking {
        withWorkflowRig { rig ->
            rig.start(workflow("waiting", waitForTemperature(), seatHeat()))
            rig.baseline(occupied = false)
            rig.occupancy(true)
            rig.awaitWaitSubscription()

            assertTrue(rig.store.setEnabled("waiting", false))
            val log = rig.awaitRuns(1).single()
            assertEquals(WorkflowRunStatus.CANCELLED, log.status)
            assertEquals(listOf(WorkflowStepLog("wait", WorkflowStepStatus.CANCELLED)), log.steps)
            assertTrue(rig.sent.isEmpty())
        }
    }

    @Test
    fun disableRevokesAQueuedCommandBeforeVehicleDispatch() = runBlocking {
        withWorkflowRig(blockGateway = true) { rig ->
            rig.start(workflow("first", seatHeat()), workflow("second", seatHeat()))
            rig.baseline(occupied = false)
            rig.occupancy(true)
            val dispatch = rig.commandSent.await()
            val first = rig.awaitQueuedCommands(2).values.single { it.receipt.commandId == dispatch }
            val queued = rig.store.logs.value.values.single { it.runId != first.request.key.runId }

            assertTrue(rig.store.setEnabled(queued.workflowId, false))
            rig.gatewayResult.complete(CommandReceipt(dispatch, CommandStatus.SUCCEEDED))

            val cancelled = rig.awaitRuns(2).single { it.workflowId == queued.workflowId }
            assertEquals(WorkflowRunStatus.CANCELLED, cancelled.status)
            assertEquals(CommandStatus.CANCELLED, cancelled.steps.single().receipt?.status)
            assertEquals(1, rig.sent.size)
        }
    }

    @Test
    fun versionReplacementKeepsDispatchedReceiptAndSkipsLaterCommands() = runBlocking {
        withWorkflowRig(blockGateway = true) { rig ->
            val definition = workflow("changing", seatHeat(), seatHeat().copy(id = "later"))
            rig.start(definition)
            rig.baseline(occupied = false)
            rig.occupancy(true)
            val dispatch = rig.commandSent.await()

            rig.store.saveWorkflow(StoredWorkflow(definition.copy(version = 2), enabled = true))
            val actual = CommandReceipt(dispatch, CommandStatus.SUCCEEDED, "Sent on version 1")
            rig.gatewayResult.complete(actual)

            val log = rig.awaitRuns(1).single()
            assertEquals(WorkflowRunStatus.CANCELLED, log.status)
            assertEquals(1, log.workflowVersion)
            assertEquals(actual, log.steps.first().receipt)
            assertEquals(WorkflowStepLog("later", WorkflowStepStatus.CANCELLED), log.steps.last())
            assertEquals(1, rig.sent.size)
        }
    }

    @Test
    fun startupMarksInterruptedRunsAndPreservesRecordedProgress() = runBlocking {
        withWorkflowRig { rig ->
            val progress = WorkflowStepLog(
                "sent", WorkflowStepStatus.SUCCEEDED, CommandReceipt("real", CommandStatus.SUCCEEDED),
            )
            val pending = WorkflowRunLog(
                "interrupted", "workflow", 1, WorkflowRunTiming(100), WorkflowRunStatus.RUNNING, listOf(progress),
            )
            val completed = pending.copy(runId = "completed", status = WorkflowRunStatus.SUCCEEDED)
            rig.store.saveRunLog(pending)
            rig.store.saveRunLog(completed)
            rig.start()

            val restored = rig.store.logs.value.getValue(pending.runId)
            assertTrue(restored.timing.interrupted)
            assertNotNull(restored.timing.finishedAtMillis)
            assertEquals(WorkflowRunStatus.CANCELLED, restored.status)
            assertEquals(pending.steps, restored.steps)
            assertFalse(rig.store.logs.value.getValue(completed.runId).timing.interrupted)
        }
    }
}
