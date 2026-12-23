package com.driveragent.vehicle.protocol.workflow

import com.driveragent.vehicle.domain.vehicle.SignalValue
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull

internal fun JsonPrimitive.toSignalValue(): SignalValue {
    booleanOrNull?.let { return SignalValue.Flag(it) }
    doubleOrNull?.let { return SignalValue.Number(it) }
    throw IllegalArgumentException("Signal value must be a boolean or number")
}
