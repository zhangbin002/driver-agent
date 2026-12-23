package com.driveragent.vehicle.ports.vehicle

import com.driveragent.vehicle.domain.vehicle.CommandKey
import com.driveragent.vehicle.domain.vehicle.CommandReceipt
import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalReadResult
import com.driveragent.vehicle.domain.vehicle.SignalUpdate

interface VehicleSignalAccess {
    suspend fun read(keys: List<SignalKey>): SignalReadResult

    suspend fun set(key: CommandKey, update: SignalUpdate): CommandReceipt
}
