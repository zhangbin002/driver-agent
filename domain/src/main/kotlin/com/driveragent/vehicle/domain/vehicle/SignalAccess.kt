package com.driveragent.vehicle.domain.vehicle

data class SignalUpdate(val key: SignalKey, val value: SignalValue)

data class SignalReadResult(
    val readings: Map<SignalKey, SignalValue>,
    val unknown: List<SignalKey>,
)
