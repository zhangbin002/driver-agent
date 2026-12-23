package io.github.zhangbin002.driveragent.domain.vehicle

enum class VehicleSignal(val wireName: String) {
    PASSENGER_OCCUPIED("passenger_occupied"),
    CABIN_TEMPERATURE("cabin_temperature_c"),
    HVAC_SETPOINT("hvac_setpoint_c"),
    DRIVER_HEATING("driver_heating"),
    PASSENGER_HEATING("passenger_heating");

    companion object {
        fun fromWireName(name: String): VehicleSignal? = entries.find { it.wireName == name }
    }
}

sealed interface SignalValue {
    data class Flag(val value: Boolean) : SignalValue
    data class Number(val value: Double) : SignalValue
}

data class VehicleReading(val value: SignalValue, val atMillis: Long)

data class VehicleSnapshot(val version: Long, val readings: Map<VehicleSignal, VehicleReading>) {
    fun currentValue(signal: VehicleSignal, nowMillis: Long, freshnessMillis: Long): SignalValue? =
        readings[signal]?.takeIf { nowMillis - it.atMillis in 0..freshnessMillis }?.value
}

sealed interface VehicleStateEvent {
    data class Baseline(val snapshot: VehicleSnapshot) : VehicleStateEvent
    data class Delta(val version: Long, val readings: Map<VehicleSignal, VehicleReading>) : VehicleStateEvent
}

data class VehicleChange(
    val before: VehicleSnapshot,
    val after: VehicleSnapshot,
    val changed: Set<VehicleSignal>,
    val updated: Set<VehicleSignal> = changed,
)
