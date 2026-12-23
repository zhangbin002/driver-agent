package io.github.zhangbin002.driveragent.protocol.workflow

import io.github.zhangbin002.driveragent.domain.vehicle.CommandReceipt
import io.github.zhangbin002.driveragent.domain.vehicle.CommandStatus
import io.github.zhangbin002.driveragent.domain.vehicle.SeatZone
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleCommand
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunLog
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunStatus
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunTiming
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStep
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStepLog
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStepStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class WorkflowJsonTest {
    @Test
    fun demoTaskRoundTripsWithDefaultStepId() {
        val workflow = WorkflowJson.decodeDefinition(fixture("passenger-seat-heating"))
        val command = WorkflowStep.Command("step-1", VehicleCommand.SeatHeating(SeatZone.PASSENGER, 2))
        assertEquals(listOf(command), workflow.steps)
        assertEquals(workflow, WorkflowJson.decodeDefinition(WorkflowJson.encodeDefinition(workflow)))
    }

    @Test
    fun sequenceRoundTripsBothClimateCommandsAndWait() {
        val workflow = WorkflowJson.decodeDefinition(fixture("cabin-comfort-sequence"))
        assertEquals(listOf("set-climate", "wait-for-climate", "step-3"), workflow.steps.map { it.id })
        assertEquals(VehicleCommand.CabinTemperature(22), (workflow.steps.first() as WorkflowStep.Command).command)
        assertEquals(12000L, (workflow.steps[1] as WorkflowStep.WaitState).timeoutMillis)
        assertEquals(workflow, WorkflowJson.decodeDefinition(WorkflowJson.encodeDefinition(workflow)))
    }

    @Test
    fun rejectsUnsupportedOrInvalidDefinitions() {
        val original = fixture("passenger-seat-heating")
        val variants = listOf(
            original.replace("workflow.v1", "workflow.v2"),
            original.replace("enterMatch", "whileMatching"),
            original.replace("true", "\"true\""),
            original.replace("lessThan", "unsupported"),
            original.replace("\"level\": 2", "\"level\": 4"),
            fixture("cabin-comfort-sequence").replace("12000", "0"),
            fixture("cabin-comfort-sequence").replace("wait-for-climate", "set-climate"),
        )
        variants.forEach { assertThrows(IllegalArgumentException::class.java) { WorkflowJson.decodeDefinition(it) } }
    }

    @Test
    fun runLogRoundTripsActualReceiptAndOptionalFields() {
        val finished = WorkflowRunLog(
            "run", "workflow", 1, WorkflowRunTiming(123, 456), WorkflowRunStatus.CANCELLED,
            listOf(
                WorkflowStepLog(
                    "sent", WorkflowStepStatus.SUCCEEDED, CommandReceipt("actual", CommandStatus.SUCCEEDED),
                ),
                WorkflowStepLog("waiting", WorkflowStepStatus.CANCELLED, detail = "Stopped"),
            ),
        )
        val running = finished.copy(timing = WorkflowRunTiming(123), status = WorkflowRunStatus.RUNNING)
        val interrupted = finished.copy(timing = finished.timing.copy(interrupted = true))
        listOf(finished, running, interrupted).forEach {
            assertEquals(it, WorkflowJson.decodeRunLog(WorkflowJson.encodeRunLog(it)))
        }
    }

    private fun fixture(name: String): String =
        requireNotNull(javaClass.getResource("/workflows/$name.json")).readText()
}
