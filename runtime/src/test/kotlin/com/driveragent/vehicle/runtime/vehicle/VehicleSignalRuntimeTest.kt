package com.driveragent.vehicle.runtime.vehicle

import com.driveragent.vehicle.domain.vehicle.CommandKey
import com.driveragent.vehicle.domain.vehicle.CommandOrigin
import com.driveragent.vehicle.domain.vehicle.CommandReceipt
import com.driveragent.vehicle.domain.vehicle.CommandRecord
import com.driveragent.vehicle.domain.vehicle.CommandRequest
import com.driveragent.vehicle.domain.vehicle.CommandStatus
import com.driveragent.vehicle.domain.vehicle.ExecutionPolicy
import com.driveragent.vehicle.domain.vehicle.SignalCatalog
import com.driveragent.vehicle.domain.vehicle.SignalDescriptor
import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalKind
import com.driveragent.vehicle.domain.vehicle.SignalSpec
import com.driveragent.vehicle.domain.vehicle.SignalUpdate
import com.driveragent.vehicle.domain.vehicle.SignalValue
import com.driveragent.vehicle.domain.vehicle.VehicleCommand
import com.driveragent.vehicle.domain.vehicle.VehicleReading
import com.driveragent.vehicle.domain.vehicle.VehicleSnapshot
import com.driveragent.vehicle.domain.vehicle.VehicleStateEvent
import com.driveragent.vehicle.ports.storage.CommandJournal
import com.driveragent.vehicle.ports.vehicle.VehicleCommandGateway
import com.driveragent.vehicle.ports.vehicle.VehicleStateSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test

class VehicleSignalRuntimeTest {
    @Test
    fun readsFreshValuesAndReportsUnknownKeys() = runBlocking {
        withTimeout(TEST_TIMEOUT) {
            val scope = CoroutineScope(coroutineContext + Job())
            try {
                val source = FakeSource()
                source.events.emit(VehicleStateEvent.Baseline(VehicleSnapshot(1, initialReadings())))
                val states = VehicleStateStore(source, scope)
                states.snapshots.first { it != null }
                val runtime = VehicleSignalRuntime(
                    catalog(),
                    states,
                    executor(scope, RecordingGateway()),
                )

                val result = runtime.read(
                    listOf(SPEED, DOOR, NOT_IN_SNAPSHOT, SignalKey("missing_key")),
                )

                assertEquals(
                    mapOf(SPEED to SignalValue.Number(42.0), DOOR to SignalValue.Flag(true)),
                    result.readings,
                )
                assertEquals(listOf(NOT_IN_SNAPSHOT, SignalKey("missing_key")), result.unknown)
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun readsLastKnownValuesEvenWhenTheirObservationIsOlderThanTenSeconds() = runBlocking {
        withTimeout(TEST_TIMEOUT) {
            val scope = CoroutineScope(coroutineContext + Job())
            try {
                val source = FakeSource()
                source.events.emit(
                    VehicleStateEvent.Baseline(
                        VehicleSnapshot(1, initialReadings().mapValues { it.value.copy(atMillis = 1L) }),
                    ),
                )
                val states = VehicleStateStore(source, scope)
                states.snapshots.first { it != null }
                val runtime = VehicleSignalRuntime(catalog(), states, executor(scope, RecordingGateway()))

                assertEquals(SignalValue.Number(42.0), runtime.read(listOf(SPEED)).readings[SPEED])
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun readsReportEveryKeyUnknownWithoutASnapshot() = runBlocking {
        withTimeout(TEST_TIMEOUT) {
            val scope = CoroutineScope(coroutineContext + Job())
            try {
                val states = VehicleStateStore(FakeSource(), scope)
                val runtime = VehicleSignalRuntime(
                    catalog(),
                    states,
                    executor(scope, RecordingGateway()),
                )

                val result = runtime.read(listOf(SPEED, DOOR))

                assertEquals(emptyMap<SignalKey, SignalValue>(), result.readings)
                assertEquals(listOf(SPEED, DOOR), result.unknown)
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun setRejectsReadOnlySignalsAndSubmitsSettableOnes() = runBlocking {
        withTimeout(TEST_TIMEOUT) {
            val scope = CoroutineScope(coroutineContext + Job())
            try {
                val gateway = RecordingGateway()
                val runtime = VehicleSignalRuntime(
                    catalog(),
                    VehicleStateStore(FakeSource(), scope),
                    executor(scope, gateway),
                )

                val rejected = runtime.set(
                    CommandKey(CommandOrigin.CHAT, "turn", "read-only"),
                    SignalUpdate(SPEED, SignalValue.Number(42.0)),
                )
                assertEquals(CommandStatus.FAILED, rejected.status)
                assertEquals(emptyList<VehicleCommand>(), gateway.sent)

                val accepted = runtime.set(
                    CommandKey(CommandOrigin.CHAT, "turn", "settable"),
                    SignalUpdate(DOOR, SignalValue.Flag(false)),
                )
                assertEquals(CommandStatus.SUCCEEDED, accepted.status)
                assertEquals(
                    listOf<VehicleCommand>(VehicleCommand.SetSignal(DOOR, SignalValue.Flag(false))),
                    gateway.sent,
                )
            } finally {
                scope.cancel()
            }
        }
    }

    private fun initialReadings() = mapOf(
        SPEED to VehicleReading(SignalValue.Number(42.0), NOW),
        DOOR to VehicleReading(SignalValue.Flag(true), NOW),
    )

    private fun executor(scope: CoroutineScope, gateway: VehicleCommandGateway) = VehicleCommandExecutor(
        gateway,
        MemoryJournal(),
        scope,
        ExecutionPolicy(catalog()),
    )

    private fun catalog() = SignalCatalog(
        listOf(
            SignalDescriptor(SPEED, "车速", "driving", SignalKind.NUMBER, SignalSpec(unit = "km/h")),
            SignalDescriptor(DOOR, "主驾车门", "body", SignalKind.FLAG, spec = SignalSpec(settable = true)),
            SignalDescriptor(NOT_IN_SNAPSHOT, "占位", "misc", SignalKind.NUMBER),
        ),
    )

    private class FakeSource : VehicleStateSource {
        val events = MutableSharedFlow<VehicleStateEvent>(replay = 1)
        override fun observe(): Flow<VehicleStateEvent> = events
    }

    private class RecordingGateway : VehicleCommandGateway {
        val sent = mutableListOf<VehicleCommand>()
        override suspend fun execute(commandId: String, command: VehicleCommand): CommandReceipt {
            sent.add(command)
            return CommandReceipt(commandId, CommandStatus.SUCCEEDED)
        }
    }

    private class MemoryJournal : CommandJournal {
        private val entries = mutableMapOf<CommandKey, CommandRecord>()
        override suspend fun find(key: CommandKey) = entries[key]
        override suspend fun unfinished() = emptyList<CommandRecord>()
        override suspend fun save(record: CommandRecord) {
            entries[record.request.key] = record
        }
    }

    private companion object {
        const val TEST_TIMEOUT = 3_000L
        const val NOW = 100_000L
        val SPEED = SignalKey("vehicle_speed")
        val DOOR = SignalKey("door_pos_front_left")
        val NOT_IN_SNAPSHOT = SignalKey("hvac_fan_speed")
    }
}
