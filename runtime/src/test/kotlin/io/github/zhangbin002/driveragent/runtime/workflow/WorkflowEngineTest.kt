package io.github.zhangbin002.driveragent.runtime.workflow

import io.github.zhangbin002.driveragent.domain.vehicle.CommandReceipt
import io.github.zhangbin002.driveragent.domain.vehicle.CommandStatus
import io.github.zhangbin002.driveragent.domain.workflow.StoredWorkflow
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunStatus
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStepLog
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStepStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkflowEngineTest {
    @Test
    fun baselineAndRepeatedMatchDoNotTriggerAndLaterEdgesDo() = runBlocking {
        withWorkflowRig { rig ->
            rig.start(workflow("edge", seatHeat()))
            rig.occupancy(true)
            rig.baseline(occupied = true)
            rig.occupancy(true)
            assertTrue(rig.store.logs.value.isEmpty())

            rig.occupancy(false)
            rig.occupancy(true)
            rig.awaitRuns(1)
            rig.occupancy(true)
            assertEquals(1, rig.store.logs.value.size)

            rig.occupancy(false)
            rig.occupancy(true)
            rig.awaitRuns(2)
            assertEquals(listOf(WorkflowRunStatus.SUCCEEDED, WorkflowRunStatus.SUCCEEDED), rig.runStatuses())
        }
    }

    @Test
    fun baselineWithoutTriggerReadingAndDisabledDefinitionDoNotStartRuns() = runBlocking {
        withWorkflowRig { rig ->
            rig.start(workflow("enabled", seatHeat()))
            rig.store.saveWorkflow(StoredWorkflow(workflow("disabled", seatHeat()), enabled = false))
            rig.baseline(occupied = null)
            rig.occupancy(true)
            assertTrue(rig.store.logs.value.isEmpty())

            rig.occupancy(false)
            rig.occupancy(true)
            assertEquals("enabled", rig.awaitRuns(1).single().workflowId)
        }
    }

    @Test
    fun missingOrStalePreconditionBlocksUntilAFreshEnteringEdge() = runBlocking {
        withWorkflowRig { rig ->
            rig.start(workflow("precondition", seatHeat()).copy(precondition = mildTemperature))
            rig.baseline(occupied = false)
            rig.occupancy(true)
            rig.occupancy(false)
            rig.temperature(20.0, atMillis = 0)
            rig.occupancy(true)
            rig.temperature(20.0)
            assertTrue(rig.store.logs.value.isEmpty())

            rig.occupancy(false)
            rig.occupancy(true)
            assertEquals(WorkflowRunStatus.SUCCEEDED, rig.awaitRuns(1).single().status)
        }
    }

    @Test
    fun parallelWorkflowsWaitForNewRevisionWithoutBlockingTheQueue() = runBlocking {
        withWorkflowRig { rig ->
            rig.start(workflow("waiting", waitForTemperature(), seatHeat()), workflow("command", seatHeat()))
            rig.baseline(occupied = false, temperature = 20.0)
            rig.occupancy(true)

            assertEquals("command", rig.awaitRuns(1).single().workflowId)
            rig.awaitWaitSubscription()
            assertEquals(setOf("waiting"), rig.engine.status.value.activeWorkflowIds)
            rig.delta(emptyMap())
            assertEquals(List(2) { WorkflowRunStatus.SUCCEEDED }, rig.awaitRuns(2).map { it.status })
            assertEquals(2, rig.sent.size)
        }
    }

    @Test
    fun aRevisionDuringTheCommandCannotSatisfyTheFollowingWait() = runBlocking {
        withWorkflowRig(blockGateway = true) { rig ->
            rig.start(workflow("sequence", seatHeat(), waitForTemperature()))
            rig.baseline(occupied = false)
            rig.occupancy(true)
            val dispatch = rig.commandSent.await()
            rig.temperature(20.0)
            val receipt = CommandReceipt(dispatch, CommandStatus.SUCCEEDED)
            rig.gatewayResult.complete(receipt)
            rig.awaitWaitSubscription()

            val progress = rig.store.logs.value.values.single()
            assertEquals(WorkflowRunStatus.RUNNING, progress.status)
            assertEquals(receipt, progress.steps.single().receipt)
            rig.delta(emptyMap())
            assertEquals(WorkflowRunStatus.SUCCEEDED, rig.awaitRuns(1).single().status)
        }
    }

    @Test
    fun aSecondEdgeWhileRunningIsExcludedAndTimeoutSkipsLaterSteps() = runBlocking {
        withWorkflowRig { rig ->
            rig.start(workflow("waiting", waitForTemperature(400), seatHeat()))
            rig.baseline(occupied = false)
            rig.occupancy(true)
            rig.awaitWaitSubscription()
            rig.occupancy(false)
            rig.occupancy(true)

            val log = rig.awaitRuns(1).single()
            assertEquals(WorkflowRunStatus.TIMED_OUT, log.status)
            assertEquals(listOf(WorkflowStepLog("wait", WorkflowStepStatus.TIMED_OUT)), log.steps)
            assertTrue(rig.sent.isEmpty())
        }
    }

    @Test
    fun stopCancelsWaitingPromptlyAndLeavesLaterStepsUnsent() = runBlocking {
        withWorkflowRig { rig ->
            rig.start(workflow("waiting", waitForTemperature(), seatHeat()))
            rig.baseline(occupied = false)
            rig.occupancy(true)
            rig.awaitWaitSubscription()

            withTimeout(1000) { rig.engine.stop() }
            val log = rig.awaitRuns(1).single()
            assertEquals(WorkflowRunStatus.CANCELLED, log.status)
            assertEquals(listOf(WorkflowStepLog("wait", WorkflowStepStatus.CANCELLED)), log.steps)
            assertTrue(rig.sent.isEmpty())
            assertFalse(rig.engine.status.value.running)
        }
    }

    @Test
    fun stopPreservesDispatchedReceiptAndCancelsQueuedCommands() = runBlocking {
        withWorkflowRig(blockGateway = true) { rig ->
            rig.start(workflow("first", seatHeat()), workflow("second", seatHeat()))
            rig.baseline(occupied = false)
            rig.occupancy(true)
            val dispatchedId = rig.commandSent.await()
            withTimeout(1000) { rig.journal.records.first { it.size == 2 } }

            val stopping = async { rig.engine.stop() }
            yield()
            assertFalse(stopping.isCompleted)
            val actual = CommandReceipt(dispatchedId, CommandStatus.SUCCEEDED, "Vehicle confirmed")
            rig.gatewayResult.complete(actual)
            withTimeout(1000) { stopping.await() }

            val steps = rig.awaitRuns(2).map { it.steps.single() }
            assertEquals(actual, steps.single { it.status == WorkflowStepStatus.SUCCEEDED }.receipt)
            val queued = steps.single { it.status == WorkflowStepStatus.CANCELLED }
            assertEquals(CommandStatus.CANCELLED, queued.receipt?.status)
            assertEquals(1, rig.sent.size)
        }
    }
}
