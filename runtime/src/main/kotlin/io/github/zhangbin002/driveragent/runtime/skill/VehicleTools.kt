package io.github.zhangbin002.driveragent.runtime.skill

import io.github.zhangbin002.driveragent.domain.chat.ToolDefinition
import io.github.zhangbin002.driveragent.domain.vehicle.SeatZone
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleCommand

internal data class VehicleTool(
    val definition: ToolDefinition,
    val command: (Map<String, String>) -> VehicleCommand?,
)

internal object VehicleTools {
    private val seat = VehicleTool(
        ToolDefinition(
            "set_seat_heating", "Set seat heating level",
            """{
                "type":"object", "required":["zone","level"], "additionalProperties":false,
                "properties":{"zone":{"enum":["driver","passenger"]},
                "level":{"type":"integer","minimum":0,"maximum":3}}
            }""".trimIndent(),
        ),
        ::seatCommand,
    )
    private val climate = VehicleTool(
        ToolDefinition(
            "set_cabin_temperature", "Set the cabin climate target temperature in Celsius",
            """{
                "type":"object", "required":["celsius"], "additionalProperties":false,
                "properties":{"celsius":{"type":"integer","minimum":16,"maximum":30}}
            }""".trimIndent(),
        ),
        ::climateCommand,
    )
    val all = listOf(seat, climate).associateBy { it.definition.name }

    private fun seatCommand(arguments: Map<String, String>): VehicleCommand? {
        if (arguments.keys != setOf("zone", "level")) return null
        val zone = when (arguments["zone"]) {
            "driver" -> SeatZone.DRIVER
            "passenger" -> SeatZone.PASSENGER
            else -> return null
        }
        val level = arguments["level"]?.toIntOrNull() ?: return null
        return VehicleCommand.SeatHeating(zone, level)
    }

    private fun climateCommand(arguments: Map<String, String>): VehicleCommand? {
        if (arguments.keys != setOf("celsius")) return null
        return arguments["celsius"]?.toIntOrNull()?.let(VehicleCommand::CabinTemperature)
    }
}
