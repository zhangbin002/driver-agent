package com.driveragent.vehicle.runtime.skill

import com.driveragent.vehicle.domain.vehicle.SeatZone
import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalValue
import com.driveragent.vehicle.domain.vehicle.VehicleCommand

internal object SignalCommands {
    fun seatCommand(arguments: Map<String, String>): VehicleCommand? {
        if (arguments.keys != setOf("zone", "level")) return null
        val zone = when (arguments["zone"]) {
            "driver" -> SeatZone.DRIVER
            "passenger" -> SeatZone.PASSENGER
            else -> return null
        }
        val level = arguments["level"]?.toIntOrNull() ?: return null
        return VehicleCommand.SeatHeating(zone, level)
    }

    fun climateCommand(arguments: Map<String, String>): VehicleCommand? {
        if (arguments.keys != setOf("celsius")) return null
        return arguments["celsius"]?.toIntOrNull()?.let(VehicleCommand::CabinTemperature)
    }

    fun hvacCommand(arguments: Map<String, String>): VehicleCommand? {
        if (arguments.keys.subtract(ARGUMENTS).isNotEmpty() || "target" !in arguments) return null
        if ("value" !in arguments) return null
        val key = HvacSignalKeys.key(arguments.getValue("target"), arguments["position"] ?: "driver") ?: return null
        val value = decodeValue(arguments.getValue("value")) ?: return null
        return VehicleCommand.SetSignal(SignalKey(key), value)
    }

    fun bodyCommand(arguments: Map<String, String>): VehicleCommand? {
        if (arguments.keys.subtract(ARGUMENTS).isNotEmpty() || "target" !in arguments) return null
        if ("value" !in arguments) return null
        val key = BodySignalKeys.key(arguments.getValue("target"), arguments["position"]) ?: return null
        val value = decodePositionalValue(arguments.getValue("target"), arguments.getValue("value")) ?: return null
        return VehicleCommand.SetSignal(SignalKey(key), value)
    }

    private fun decodePositionalValue(target: String, text: String): SignalValue? {
        if (target in POSITION_TARGETS) return positionValue(text)
        return decodeValue(text)
    }

    private fun positionValue(text: String): SignalValue? = when (text.lowercase()) {
        "open", "on" -> SignalValue.Number(FULLY_OPEN_PERCENT)
        "close", "off" -> SignalValue.Number(0.0)
        else -> text.toDoubleOrNull()?.let(SignalValue::Number)
    }

    private fun decodeValue(text: String): SignalValue? = when (text.lowercase()) {
        "on", "open", "true" -> SignalValue.Flag(true)
        "off", "close", "false" -> SignalValue.Flag(false)
        else -> text.toDoubleOrNull()?.let(SignalValue::Number)
    }

    private const val FULLY_OPEN_PERCENT = 100.0
    private val ARGUMENTS = setOf("target", "position", "value")
    private val POSITION_TARGETS = setOf("window", "sunroof", "sunshade", "ambient_light")
}

private object HvacSignalKeys {
    fun key(target: String, position: String): String? = when (target) {
        "temperature" -> temperatureKey(position)
        "fan_speed" -> fanSpeedKey(position)
        "wind_direction" -> positionalKey("hvac_wind_direction", position)
        "mode" -> fixedKey(target)
        "ac_on" -> acKey(position)
        "seat_heating" -> seatHeatingKey(position)
        "seat_ventilation" -> seatComfortKey("seat_ventilation", position)
        "seat_massage" -> seatComfortKey("seat_massage", position)
        else -> fixedKey(target)
    }

    private fun fixedKey(target: String): String? = when (target) {
        "mode" -> "hvac_mode"
        "recirculation" -> "hvac_recirculation"
        "air_purification" -> "air_purification_on"
        else -> null
    }

    private fun temperatureKey(position: String): String? = when (position) {
        "driver" -> "hvac_temperature_driver"
        "passenger" -> "hvac_temperature_passenger"
        "rear" -> "hvac_temperature_rear"
        else -> null
    }

    private fun seatComfortKey(base: String, position: String): String? = when (position) {
        "driver" -> "${base}_driver"
        "passenger" -> "${base}_passenger"
        else -> null
    }

    private fun fanSpeedKey(position: String): String? = when (position) {
        "driver" -> "hvac_fan_speed"
        "passenger" -> "hvac_fan_speed_passenger"
        "rear" -> "hvac_fan_speed_rear"
        else -> null
    }

    private fun acKey(position: String): String? = when (position) {
        "rear" -> "hvac_ac_on_rear"
        "driver", "passenger" -> "hvac_ac_on"
        else -> null
    }

    private fun seatHeatingKey(position: String): String? = when (position) {
        "driver" -> "driver_heating"
        "passenger" -> "passenger_heating"
        else -> null
    }

    private fun positionalKey(base: String, position: String): String? = when (position) {
        "driver" -> base
        "passenger" -> "${base}_passenger"
        "rear" -> "${base}_rear"
        else -> null
    }
}

private object BodySignalKeys {
    fun key(target: String, position: String?): String? = when (target) {
        "door" -> position?.let(::doorKey)
        "window" -> position?.let(::windowKey)
        "child_lock" -> position?.let(::childLockKey)
        else -> fixedKey(target)
    }

    private fun fixedKey(target: String): String? = when (target) {
        "trunk" -> "trunk_pos"
        "head_light" -> "head_light_switch"
        "rear_fog_lamp" -> "rear_fog_lamp_switch"
        "sunroof" -> "sunroof_pos"
        "sunshade" -> "sunshade_pos"
        "ambient_light" -> "ambient_light_brightness"
        else -> null
    }

    private fun doorKey(position: String): String? = when (position) {
        "front_left" -> "door_pos_front_left"
        "front_right" -> "door_pos_front_right"
        "rear_left" -> "door_pos_rear_left"
        "rear_right" -> "door_pos_rear_right"
        else -> null
    }

    private fun windowKey(position: String): String? = when (position) {
        "front_left" -> "window_pos_front_left"
        "front_right" -> "window_pos_front_right"
        "rear_left" -> "window_pos_rear_left"
        "rear_right" -> "window_pos_rear_right"
        else -> null
    }

    private fun childLockKey(position: String): String? = when (position) {
        "rear_left" -> "child_lock_rear_left"
        "rear_right" -> "child_lock_rear_right"
        else -> null
    }
}
