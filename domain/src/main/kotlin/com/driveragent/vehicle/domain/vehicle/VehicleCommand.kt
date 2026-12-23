package com.driveragent.vehicle.domain.vehicle

enum class SeatZone { DRIVER, PASSENGER }

sealed interface VehicleCommand {
    data class SeatHeating(val zone: SeatZone, val level: Int) : VehicleCommand
    data class CabinTemperature(val celsius: Int) : VehicleCommand
    data class SetSignal(val key: SignalKey, val value: SignalValue) : VehicleCommand
}

data class CommandReceipt(val commandId: String, val status: CommandStatus, val detail: String = "")

enum class CommandStatus { QUEUED, SENT, SUCCEEDED, FAILED, CANCELLED, UNKNOWN;
    val isTerminal: Boolean get() = this != QUEUED && this != SENT
}
