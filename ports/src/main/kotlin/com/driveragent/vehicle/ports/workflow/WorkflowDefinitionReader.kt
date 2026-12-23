package com.driveragent.vehicle.ports.workflow

import com.driveragent.vehicle.domain.workflow.WorkflowDefinition

fun interface WorkflowDefinitionReader {
    fun read(json: String): WorkflowDefinition
}
