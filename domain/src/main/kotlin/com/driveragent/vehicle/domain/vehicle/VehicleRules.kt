package com.driveragent.vehicle.domain.vehicle

object VehicleRules {
    private const val MAX_HEATING_LEVEL = 3
    private const val MIN_CABIN_SETPOINT = 16
    private const val MAX_CABIN_SETPOINT = 30

    val heatingLevels = 0..MAX_HEATING_LEVEL
    val temperatureRange = MIN_CABIN_SETPOINT..MAX_CABIN_SETPOINT

    fun structuralError(command: VehicleCommand): String? = when (command) {
        is VehicleCommand.SeatHeating -> "Seat heating level must be 0–3".takeIf {
            command.level !in heatingLevels
        }
        is VehicleCommand.CabinTemperature -> "Cabin setpoint must be 16–30 °C".takeIf {
            command.celsius !in temperatureRange
        }
        is VehicleCommand.SetSignal -> "Signal key must not be blank".takeIf {
            command.key.wireName.isBlank()
        }
    }

    fun validationError(command: VehicleCommand, catalog: SignalCatalog? = null): String? {
        structuralError(command)?.let { return it }
        if (command !is VehicleCommand.SetSignal) return null
        return signalError(command, catalog)
    }

    private fun signalError(command: VehicleCommand.SetSignal, catalog: SignalCatalog?): String? {
        val descriptor = catalog?.find(command.key) ?: return "Unknown signal '${command.key.wireName}'"
        if (!descriptor.spec.settable) return "${descriptor.displayName} is read-only"
        if (!descriptor.accepts(command.value)) {
            return "${descriptor.displayName} requires a ${descriptor.kind.name.lowercase()} value"
        }
        return (command.value as? SignalValue.Number)?.let(descriptor::rangeError)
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
