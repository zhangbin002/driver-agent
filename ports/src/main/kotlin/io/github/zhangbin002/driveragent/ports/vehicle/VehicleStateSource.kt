package io.github.zhangbin002.driveragent.ports.vehicle

import io.github.zhangbin002.driveragent.domain.vehicle.SignalValue
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleSignal
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleStateEvent
import kotlinx.coroutines.flow.Flow

interface VehicleStateSource {
    fun observe(): Flow<VehicleStateEvent>
}

interface SimulatedVehicleInput {
    suspend fun setSignal(signal: VehicleSignal, value: SignalValue)
}
