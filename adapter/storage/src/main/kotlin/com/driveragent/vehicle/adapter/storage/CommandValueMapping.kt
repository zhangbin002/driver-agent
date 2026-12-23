package com.driveragent.vehicle.adapter.storage

import com.driveragent.vehicle.domain.vehicle.SeatZone
import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalValue
import com.driveragent.vehicle.domain.vehicle.VehicleCommand

internal fun VehicleCommand.toColumns() = when (this) {
    is VehicleCommand.CabinTemperature -> CommandColumns("cabin_temperature", null, celsius, null)
    is VehicleCommand.SeatHeating -> CommandColumns("seat_heating", zone.toStoredValue(), level, null)
    is VehicleCommand.SetSignal -> CommandColumns("set_signal", null, 0, signalColumns())
}

private fun VehicleCommand.SetSignal.signalColumns() = SignalValueColumns(
    key.wireName,
    value.toKind(),
    value.toNumber(),
    value.toFlag(),
)

internal fun CommandColumns.toCommand(): VehicleCommand = when (kind) {
    "cabin_temperature" -> VehicleCommand.CabinTemperature(value)
    "seat_heating" -> VehicleCommand.SeatHeating(zoneFromStorage(zone), value)
    "set_signal" -> VehicleCommand.SetSignal(
        SignalKey(requireNotNull(signal?.key) { "Persisted set_signal command lacks a key" }),
        decodeValue(signal?.kind, signal?.number, signal?.flag),
    )
    else -> error("Unsupported persisted command kind")
}

private fun SignalValue.toKind() = when (this) {
    is SignalValue.Flag -> "flag"
    is SignalValue.Number -> "number"
}

private fun SignalValue.toNumber() = (this as? SignalValue.Number)?.value

private fun SignalValue.toFlag() = (this as? SignalValue.Flag)?.value

private fun decodeValue(kind: String?, number: Double?, flag: Boolean?): SignalValue = when (kind) {
    "flag" -> SignalValue.Flag(requireNotNull(flag) { "Persisted flag value is missing" })
    "number" -> SignalValue.Number(requireNotNull(number) { "Persisted number value is missing" })
    else -> error("Unsupported persisted signal value kind")
}

private fun SeatZone.toStoredValue() = when (this) {
    SeatZone.DRIVER -> "driver"
    SeatZone.PASSENGER -> "passenger"
}

private fun zoneFromStorage(value: String?) = when (value) {
    "driver" -> SeatZone.DRIVER
    "passenger" -> SeatZone.PASSENGER
    else -> error("Unsupported persisted seat zone")
}
