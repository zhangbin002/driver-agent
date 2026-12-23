package com.driveragent.vehicle.domain.vehicle

sealed interface SignalValue {
    data class Flag(val value: Boolean) : SignalValue
    data class Number(val value: Double) : SignalValue
}

data class VehicleReading(val value: SignalValue, val atMillis: Long)

data class VehicleSnapshot(val version: Long, val readings: Map<SignalKey, VehicleReading>) {
    fun currentValue(signal: SignalKey): SignalValue? = readings[signal]?.value

    fun freshValue(signal: SignalKey, nowMillis: Long, freshnessMillis: Long): SignalValue? =
        readings[signal]?.takeIf { nowMillis - it.atMillis in 0..freshnessMillis }?.value
}

sealed interface VehicleStateEvent {
    data class Baseline(val snapshot: VehicleSnapshot) : VehicleStateEvent
    data class Delta(val version: Long, val readings: Map<SignalKey, VehicleReading>) : VehicleStateEvent
}

data class VehicleChange(
    val before: VehicleSnapshot,
    val after: VehicleSnapshot,
    val changed: Set<SignalKey>,
    val updated: Set<SignalKey> = changed,
)
