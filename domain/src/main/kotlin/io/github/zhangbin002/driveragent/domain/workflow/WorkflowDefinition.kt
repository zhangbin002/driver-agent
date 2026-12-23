package io.github.zhangbin002.driveragent.domain.workflow

import io.github.zhangbin002.driveragent.domain.vehicle.VehicleCommand
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleRules

data class WorkflowDefinition(
    val id: String,
    val version: Int,
    val name: String,
    val trigger: WorkflowTrigger,
    val precondition: WorkflowCondition?,
    val steps: List<WorkflowStep>,
) {
    init {
        require(id.isNotBlank()) { "Workflow ID must not be blank" }
        require(version > 0) { "Workflow version must be positive" }
        require(name.isNotBlank()) { "Workflow name must not be blank" }
        require(steps.isNotEmpty()) { "Workflow must have at least one step" }
        require(steps.all { it.id.isNotBlank() }) { "Step IDs must not be blank" }
        require(steps.map { it.id }.toSet().size == steps.size) { "Step IDs must be unique" }
    }
}

sealed interface WorkflowStep {
    val id: String

    data class Command(override val id: String, val command: VehicleCommand) : WorkflowStep {
        init {
            VehicleRules.validationError(command)?.let { throw IllegalArgumentException(it) }
        }
    }

    data class Check(override val id: String, val condition: WorkflowCondition) : WorkflowStep

    data class WaitState(
        override val id: String,
        val condition: WorkflowCondition,
        val timeoutMillis: Long,
    ) : WorkflowStep {
        init {
            require(timeoutMillis > 0) { "Wait timeout must be positive" }
        }
    }
}

data class StoredWorkflow(val definition: WorkflowDefinition, val enabled: Boolean)
