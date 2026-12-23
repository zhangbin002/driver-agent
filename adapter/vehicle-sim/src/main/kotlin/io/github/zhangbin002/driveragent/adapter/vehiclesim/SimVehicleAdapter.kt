package io.github.zhangbin002.driveragent.adapter.vehiclesim

import io.github.zhangbin002.driveragent.domain.vehicle.CommandReceipt
import io.github.zhangbin002.driveragent.domain.vehicle.CommandStatus
import io.github.zhangbin002.driveragent.domain.vehicle.SeatZone
import io.github.zhangbin002.driveragent.domain.vehicle.SignalValue
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleCommand
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleReading
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleSignal
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleSnapshot
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleStateEvent
import io.github.zhangbin002.driveragent.ports.vehicle.SimulatedVehicleInput
import io.github.zhangbin002.driveragent.ports.vehicle.VehicleCommandGateway
import io.github.zhangbin002.driveragent.ports.vehicle.VehicleStateSource
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow

class SimVehicleAdapter(private val nowMillis: () -> Long = System::currentTimeMillis) :
    VehicleStateSource, VehicleCommandGateway, SimulatedVehicleInput {
    private val lock = Any()
    private val listeners = mutableSetOf<SendChannel<VehicleStateEvent>>()
    private val readings = initialSignals().mapValues { VehicleReading(it.value, nowMillis()) }.toMutableMap()
    private var version = 0L

    override fun observe() = callbackFlow {
        synchronized(lock) {
            val baseline = readings.mapValues { VehicleReading(it.value.value, nowMillis()) }
            trySend(VehicleStateEvent.Baseline(VehicleSnapshot(version, baseline)))
            listeners.add(channel)
        }
        awaitClose { synchronized(lock) { listeners.remove(channel) } }
    }

    override suspend fun setSignal(signal: VehicleSignal, value: SignalValue) {
        synchronized(lock) {
            val reading = VehicleReading(value, nowMillis())
            readings[signal] = reading
            val delta = VehicleStateEvent.Delta(++version, mapOf(signal to reading))
            listeners.forEach { listener ->
                if (listener.trySend(delta).isFailure) {
                    listener.close(IllegalStateException("Vehicle signal subscriber fell behind"))
                }
            }
        }
    }

    override suspend fun execute(commandId: String, command: VehicleCommand): CommandReceipt {
        when (command) {
            is VehicleCommand.CabinTemperature -> setNumber(VehicleSignal.HVAC_SETPOINT, command.celsius)
            is VehicleCommand.SeatHeating -> setNumber(command.zone.heatingSignal(), command.level)
        }
        return CommandReceipt(commandId, CommandStatus.SUCCEEDED)
    }

    private suspend fun setNumber(signal: VehicleSignal, value: Int) {
        setSignal(signal, SignalValue.Number(value.toDouble()))
    }

    private fun SeatZone.heatingSignal() = when (this) {
        SeatZone.DRIVER -> VehicleSignal.DRIVER_HEATING
        SeatZone.PASSENGER -> VehicleSignal.PASSENGER_HEATING
    }

    private companion object {
        const val DEFAULT_TEMPERATURE = 22.0

        fun initialSignals() = mapOf(
            VehicleSignal.PASSENGER_OCCUPIED to SignalValue.Flag(false),
            VehicleSignal.CABIN_TEMPERATURE to SignalValue.Number(DEFAULT_TEMPERATURE),
            VehicleSignal.HVAC_SETPOINT to SignalValue.Number(DEFAULT_TEMPERATURE),
            VehicleSignal.DRIVER_HEATING to SignalValue.Number(0.0),
            VehicleSignal.PASSENGER_HEATING to SignalValue.Number(0.0),
        )
    }
}
