package io.github.zhangbin002.driveragent.protocol.workflow

import io.github.zhangbin002.driveragent.domain.vehicle.SeatZone
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleCommand
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStep
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal object WorkflowCommandJson {
    private const val SEAT_HEATING = "set_seat_heating"
    private const val CABIN_TEMPERATURE = "set_cabin_temperature"

    fun decode(step: JsonObject): VehicleCommand {
        val arguments = step.obj("arguments")
        return when (val action = step.string("action")) {
            SEAT_HEATING -> VehicleCommand.SeatHeating(decodeZone(arguments.string("zone")), arguments.int("level"))
            CABIN_TEMPERATURE -> VehicleCommand.CabinTemperature(arguments.int("celsius"))
            else -> throw IllegalArgumentException("Unsupported workflow action '$action'")
        }
    }

    fun encode(step: WorkflowStep.Command): JsonObject = buildJsonObject {
        put("type", "command")
        put("id", step.id)
        when (val command = step.command) {
            is VehicleCommand.SeatHeating -> {
                put("action", SEAT_HEATING)
                put("arguments", buildJsonObject {
                    put("zone", command.zone.name.lowercase())
                    put("level", command.level)
                })
            }
            is VehicleCommand.CabinTemperature -> {
                put("action", CABIN_TEMPERATURE)
                put("arguments", buildJsonObject { put("celsius", command.celsius) })
            }
        }
    }

    private fun decodeZone(name: String): SeatZone =
        requireNotNull(SeatZone.entries.find { it.name.lowercase() == name }) { "Unknown seat zone '$name'" }
}
