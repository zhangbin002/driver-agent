package com.driveragent.vehicle.ports.vehicle

import com.driveragent.vehicle.domain.vehicle.CommandReceipt
import com.driveragent.vehicle.domain.vehicle.VehicleCommand

interface VehicleCommandGateway {
    suspend fun execute(commandId: String, command: VehicleCommand): CommandReceipt
}
