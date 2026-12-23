package io.github.zhangbin002.driveragent.domain.vehicle

object VehicleRules {
    private const val MAX_HEATING_LEVEL = 3
    private const val MIN_CABIN_SETPOINT = 16
    private const val MAX_CABIN_SETPOINT = 30

    val heatingLevels = 0..MAX_HEATING_LEVEL
    val temperatureRange = MIN_CABIN_SETPOINT..MAX_CABIN_SETPOINT

    fun validationError(command: VehicleCommand): String? = when (command) {
        is VehicleCommand.SeatHeating -> "Seat heating level must be 0–3".takeIf {
            command.level !in heatingLevels
        }
        is VehicleCommand.CabinTemperature -> "Cabin setpoint must be 16–30 °C".takeIf {
            command.celsius !in temperatureRange
        }
    }
}

object VehicleStateReducer {
    fun apply(snapshot: VehicleSnapshot, delta: VehicleStateEvent.Delta): VehicleChange? {
        if (delta.version <= snapshot.version) return null
        val readings = delta.readings.filter { (signal, reading) ->
            val previous = snapshot.readings[signal]
            previous == null || reading.atMillis >= previous.atMillis
        }
        val changed = readings.filter { (signal, reading) ->
            reading.value != snapshot.readings[signal]?.value
        }.keys
        val after = VehicleSnapshot(delta.version, snapshot.readings + readings)
        return VehicleChange(snapshot, after, changed, readings.keys)
    }
}
