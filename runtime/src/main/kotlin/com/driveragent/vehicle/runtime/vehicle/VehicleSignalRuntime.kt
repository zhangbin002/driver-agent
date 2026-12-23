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
import com.driveragent.vehicle.ports.diagnostics.DebugTraceSink
import com.driveragent.vehicle.ports.vehicle.VehicleSignalAccess

class VehicleSignalRuntime(
    private val catalog: SignalCatalog,
    private val states: VehicleStateStore,
    private val executor: VehicleCommandExecutor,
    private val trace: DebugTraceSink = DebugTraceSink.NONE,
) : VehicleSignalAccess {

    override suspend fun read(keys: List<SignalKey>): SignalReadResult {
        val snapshot = states.snapshots.value ?: return SignalReadResult(emptyMap(), keys).also {
            trace.record(
                "signal",
                "read",
                mapOf("keys" to keys.joinToString(), "unknown" to keys.joinToString()),
            )
        }
        val result = SignalReadResult(collect(keys, snapshot), missing(keys, snapshot))
        trace.record(
            "signal",
            "read",
            mapOf(
                "keys" to keys.joinToString(),
                "returned" to result.readings.keys.joinToString(),
                "unknown" to result.unknown.joinToString(),
                "version" to snapshot.version.toString(),
            ),
        )
        return result
    }

    override suspend fun set(key: CommandKey, update: SignalUpdate): CommandReceipt = executor.submit(
        CommandRequest(key, VehicleCommand.SetSignal(update.key, update.value)),
    )

    private fun collect(
        keys: List<SignalKey>,
        snapshot: VehicleSnapshot,
    ): Map<SignalKey, SignalValue> = buildMap {
        keys.forEach { key -> snapshot.currentValue(key)?.let { put(key, it) } }
    }

    private fun missing(keys: List<SignalKey>, snapshot: VehicleSnapshot): List<SignalKey> =
        keys.filter { catalog.find(it) == null || snapshot.currentValue(it) == null }
}
