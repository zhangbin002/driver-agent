package com.driveragent.vehicle.ports.vehicle

import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalValue
import com.driveragent.vehicle.domain.vehicle.VehicleStateEvent
import kotlinx.coroutines.flow.Flow

interface VehicleStateSource {
    fun observe(): Flow<VehicleStateEvent>
}

interface SimulatedVehicleInput {
    suspend fun setSignal(signal: SignalKey, value: SignalValue)
}
