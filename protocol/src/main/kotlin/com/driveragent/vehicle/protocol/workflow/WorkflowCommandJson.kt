package com.driveragent.vehicle.protocol.workflow

import com.driveragent.vehicle.domain.vehicle.SeatZone
import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalValue
import com.driveragent.vehicle.domain.vehicle.VehicleCommand
import com.driveragent.vehicle.domain.workflow.WorkflowStep
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal object WorkflowCommandJson {
    private const val SEAT_HEATING = "set_seat_heating"
    private const val CABIN_TEMPERATURE = "set_cabin_temperature"
    private const val SET_SIGNAL = "set_signal"

    fun decode(step: JsonObject): VehicleCommand {
        val arguments = step.obj("arguments")
        return when (val action = step.string("action")) {
            SEAT_HEATING -> VehicleCommand.SeatHeating(decodeZone(arguments.string("zone")), arguments.int("level"))
            CABIN_TEMPERATURE -> VehicleCommand.CabinTemperature(arguments.int("celsius"))
            SET_SIGNAL -> VehicleCommand.SetSignal(SignalKey(arguments.string("key")), decodeSignalValue(arguments))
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
            is VehicleCommand.SetSignal -> {
                put("action", SET_SIGNAL)
                put("arguments", buildJsonObject {
                    put("key", command.key.wireName)
                    when (val value = command.value) {
                        is SignalValue.Flag -> put("value", value.value)
                        is SignalValue.Number -> put("value", value.value)
                    }
                })
            }
        }
    }

    private fun decodeZone(name: String): SeatZone =
        requireNotNull(SeatZone.entries.find { it.name.lowercase() == name }) { "Unknown seat zone '$name'" }

    private fun decodeSignalValue(arguments: JsonObject): SignalValue {
        val primitive = arguments.primitive("value").takeUnless { it.isString }
            ?: throw IllegalArgumentException("Signal value must be a boolean or number")
        return primitive.toSignalValue()
    }
}
