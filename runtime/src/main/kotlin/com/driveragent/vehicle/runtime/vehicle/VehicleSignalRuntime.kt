package com.driveragent.vehicle.runtime.vehicle

import com.driveragent.vehicle.domain.vehicle.CommandKey
import com.driveragent.vehicle.domain.vehicle.CommandReceipt
import com.driveragent.vehicle.domain.vehicle.CommandRequest
import com.driveragent.vehicle.domain.vehicle.SignalCatalog
import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalReadResult
import com.driveragent.vehicle.domain.vehicle.SignalUpdate
import com.driveragent.vehicle.domain.vehicle.SignalValue
import com.driveragent.vehicle.domain.vehicle.VehicleCommand
import com.driveragent.vehicle.domain.vehicle.VehicleSnapshot
import com.driveragent.vehicle.ports.vehicle.VehicleSignalAccess

class VehicleSignalRuntime(
    private val catalog: SignalCatalog,
    private val states: VehicleStateStore,
    private val executor: VehicleCommandExecutor,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : VehicleSignalAccess {

    override suspend fun read(keys: List<SignalKey>): SignalReadResult {
        val snapshot = states.snapshots.value ?: return SignalReadResult(emptyMap(), keys)
        val now = nowMillis()
        return SignalReadResult(collect(keys, snapshot, now), missing(keys, snapshot, now))
    }

    override suspend fun set(key: CommandKey, update: SignalUpdate): CommandReceipt = executor.submit(
        CommandRequest(key, VehicleCommand.SetSignal(update.key, update.value)),
    )

    private fun collect(
        keys: List<SignalKey>,
        snapshot: VehicleSnapshot,
        now: Long,
    ): Map<SignalKey, SignalValue> = buildMap {
        keys.forEach { key ->
            snapshot.currentValue(key, now, READ_FRESH_MILLIS)?.let { put(key, it) }
        }
    }

    private fun missing(keys: List<SignalKey>, snapshot: VehicleSnapshot, now: Long): List<SignalKey> =
        keys.filter { catalog.find(it) == null || snapshot.currentValue(it, now, READ_FRESH_MILLIS) == null }

    private companion object {
        const val READ_FRESH_MILLIS = 10_000L
    }
}
