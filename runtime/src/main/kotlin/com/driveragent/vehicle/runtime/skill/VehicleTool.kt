package com.driveragent.vehicle.runtime.skill

import com.driveragent.vehicle.domain.chat.ToolDefinition
import com.driveragent.vehicle.domain.vehicle.VehicleCommand

internal sealed interface VehicleTool {
    val definition: ToolDefinition

    data class Write(
        override val definition: ToolDefinition,
        val build: (Map<String, String>) -> VehicleCommand?,
    ) : VehicleTool

    data class Query(
        override val definition: ToolDefinition,
        val run: suspend (Map<String, String>) -> String,
    ) : VehicleTool
}
