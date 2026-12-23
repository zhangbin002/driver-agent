package io.github.zhangbin002.driveragent.ports.vehicle

import io.github.zhangbin002.driveragent.domain.vehicle.CommandReceipt
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleCommand

interface VehicleCommandGateway {
    suspend fun execute(commandId: String, command: VehicleCommand): CommandReceipt
}
