package com.driveragent.vehicle.runtime.skill

import com.driveragent.vehicle.domain.chat.ToolDefinition
import com.driveragent.vehicle.domain.vehicle.SignalCatalog
import com.driveragent.vehicle.domain.vehicle.SignalDescriptor
import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.ports.vehicle.VehicleSignalAccess

internal class VehicleTools(
    private val catalog: SignalCatalog,
    private val signals: VehicleSignalAccess,
) {
    fun all(): Map<String, VehicleTool> = listOf(
        seatHeating(), cabinTemperature(), readSignals(), hvacControl(), bodyControl(),
    ).associateBy { it.definition.name }

    private fun seatHeating() = VehicleTool.Write(
        ToolDefinition(
            "set_seat_heating", "Set seat heating level",
            """{
                "type":"object", "required":["zone","level"], "additionalProperties":false,
                "properties":{"zone":{"enum":["driver","passenger"]},
                "level":{"type":"integer","minimum":0,"maximum":3}}
            }""".trimIndent(),
        ),
        SignalCommands::seatCommand,
    )

    private fun cabinTemperature() = VehicleTool.Write(
        ToolDefinition(
            "set_cabin_temperature", "Set the cabin climate target temperature in Celsius",
            """{
                "type":"object", "required":["celsius"], "additionalProperties":false,
                "properties":{"celsius":{"type":"integer","minimum":16,"maximum":30}}
            }""".trimIndent(),
        ),
        SignalCommands::climateCommand,
    )

    private fun readSignals() = VehicleTool.Query(
        ToolDefinition(
            "read_vehicle_signals", "Read current vehicle signal values by key",
            READ_SCHEMA,
        ),
        ::read,
    )

    private fun hvacControl() = VehicleTool.Write(
        ToolDefinition(
            "set_hvac_control",
            "Control cabin climate: temperature, fan speed, AC on/off, mode, wind direction, recirculation, "
                + "air purification, seat heating, ventilation or massage",
            HVAC_SCHEMA,
        ),
        SignalCommands::hvacCommand,
    )

    private fun bodyControl() = VehicleTool.Write(
        ToolDefinition(
            "set_body_control",
            "Control body equipment: doors, trunk, windows, sunroof, sunshade, child lock, "
                + "head light, rear fog lamp, ambient light. Doors and trunk require the vehicle to be stationary",
            BODY_SCHEMA,
        ),
        SignalCommands::bodyCommand,
    )

    private suspend fun read(arguments: Map<String, String>): String {
        val requested = arguments["keys"].orEmpty().split(',').map(String::trim).filter(String::isNotEmpty)
        val keys = if (requested.isEmpty()) {
            catalog.exposed().map(SignalDescriptor::key)
        } else {
            requested.map(::SignalKey)
        }
        return SignalReports.format(signals.read(keys), catalog)
    }

    private companion object {
        val READ_SCHEMA = """{
            "type":"object", "additionalProperties":false,
            "properties":{"keys":{"type":"string",
            "description":"逗号分隔的信号 key 列表；留空返回全部可读信号"}}
        }""".trimIndent()

        val HVAC_SCHEMA = """{
            "type":"object", "required":["target","value"], "additionalProperties":false,
            "properties":{
                "target":{"enum":["temperature","fan_speed","ac_on","mode","wind_direction",
                    "recirculation","air_purification","seat_heating","seat_ventilation","seat_massage"]},
                "position":{"enum":["driver","passenger","rear"]},
                "value":{"type":"string","description":"数值（如 24、2）或 on/off"}
            }
        }""".trimIndent()

        val BODY_SCHEMA = """{
            "type":"object", "required":["target","value"], "additionalProperties":false,
            "properties":{
                "target":{"enum":["door","trunk","window","sunroof","sunshade","child_lock",
                    "head_light","rear_fog_lamp","ambient_light"]},
                "position":{"enum":["front_left","front_right","rear_left","rear_right"]},
                "value":{"type":"string","description":"on/off、open/close 或 0-100 数值（车窗/天窗开度百分比）"}
            }
        }""".trimIndent()
    }
}
