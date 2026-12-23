package com.driveragent.vehicle.adapter.vehiclesim

import com.driveragent.vehicle.domain.vehicle.CommandReceipt
import com.driveragent.vehicle.domain.vehicle.CommandStatus
import com.driveragent.vehicle.domain.vehicle.SeatZone
import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalValue
import com.driveragent.vehicle.domain.vehicle.VehicleCommand
import com.driveragent.vehicle.domain.vehicle.VehicleReading
import com.driveragent.vehicle.domain.vehicle.VehicleSnapshot
import com.driveragent.vehicle.domain.vehicle.VehicleStateEvent
import com.driveragent.vehicle.ports.vehicle.SimulatedVehicleInput
import com.driveragent.vehicle.ports.vehicle.VehicleCommandGateway
import com.driveragent.vehicle.ports.vehicle.VehicleStateSource
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow

class SimVehicleAdapter(
    initial: Map<SignalKey, SignalValue>,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : VehicleStateSource, VehicleCommandGateway, SimulatedVehicleInput {
    private val lock = Any()
    private val listeners = mutableSetOf<SendChannel<VehicleStateEvent>>()
    private val readings = initial.mapValues { VehicleReading(it.value, nowMillis()) }.toMutableMap()
    private var version = 0L

    override fun observe() = callbackFlow {
        synchronized(lock) {
            val baseline = readings.mapValues { VehicleReading(it.value.value, nowMillis()) }
            trySend(VehicleStateEvent.Baseline(VehicleSnapshot(version, baseline)))
            listeners.add(channel)
        }
        awaitClose { synchronized(lock) { listeners.remove(channel) } }
    }

    override suspend fun setSignal(signal: SignalKey, value: SignalValue) {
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
            is VehicleCommand.CabinTemperature -> setNumber(HVAC_SETPOINT, command.celsius)
            is VehicleCommand.SeatHeating -> setNumber(heatingKey(command.zone), command.level)
            is VehicleCommand.SetSignal -> setSignal(command.key, command.value)
        }
        return CommandReceipt(commandId, CommandStatus.SUCCEEDED)
    }

    private suspend fun setNumber(signal: SignalKey, value: Int) {
        setSignal(signal, SignalValue.Number(value.toDouble()))
    }

    private fun heatingKey(zone: SeatZone): SignalKey = when (zone) {
        SeatZone.DRIVER -> DRIVER_HEATING
        SeatZone.PASSENGER -> PASSENGER_HEATING
    }

    private companion object {
        val HVAC_SETPOINT = SignalKey("hvac_setpoint_c")
        val DRIVER_HEATING = SignalKey("driver_heating")
        val PASSENGER_HEATING = SignalKey("passenger_heating")
    }
}
