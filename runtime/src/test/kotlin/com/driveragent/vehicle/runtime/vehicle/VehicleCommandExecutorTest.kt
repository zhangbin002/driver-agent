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
import com.driveragent.vehicle.domain.vehicle.SignalValue
import com.driveragent.vehicle.domain.vehicle.VehicleCommand
import com.driveragent.vehicle.domain.vehicle.VehicleReading
import com.driveragent.vehicle.domain.vehicle.VehicleSafetyPolicy
import com.driveragent.vehicle.domain.vehicle.VehicleSnapshot
import com.driveragent.vehicle.ports.storage.CommandJournal
import com.driveragent.vehicle.ports.vehicle.VehicleCommandGateway
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleCommandExecutorTest {
    @Test
    fun executesBothOriginsInOrderAndRejectsInvalidatedWork() = runBlocking {
        withTimeout(TEST_TIMEOUT) {
            val journal = MemoryJournal()
            val gateway = BlockingGateway()
            val scope = CoroutineScope(coroutineContext + Job())
            try {
                val queue = VehicleCommandExecutor(gateway, journal, scope)
                val chat = async { queue.submit(request(CommandOrigin.CHAT, "chat")) }
                gateway.entered.await()
                val stale = request(CommandOrigin.WORKFLOW, "stale")
                val cancelled = async { queue.submit(stale) { false } }
                journal.queued.getValue(stale.key.stepId).await()
                val fresh = request(CommandOrigin.WORKFLOW, "fresh")
                val workflow = async { queue.submit(fresh) }
                journal.queued.getValue(fresh.key.stepId).await()
                gateway.release.complete(Unit)
                assertEquals(CommandStatus.CANCELLED, cancelled.await().status)
                assertEquals(listOf(chat.await().commandId, workflow.await().commandId), gateway.ids)
                assertEquals(workflow.await(), queue.submit(fresh))
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun safetyAuditDeniesDoorCommandsWhileDriving() = runBlocking {
        withTimeout(TEST_TIMEOUT) {
            val journal = MemoryJournal()
            val gateway = ImmediateGateway()
            val scope = CoroutineScope(coroutineContext + Job())
            try {
                val queue = VehicleCommandExecutor(
                    gateway,
                    journal,
                    scope,
                    ExecutionPolicy(auditCatalog(), snapshot = { drivingSnapshot() }),
                )

                val receipt = queue.submit(doorRequest(CommandOrigin.CHAT, "door"))

                assertEquals(CommandStatus.FAILED, receipt.status)
                assertTrue(receipt.detail.contains(VehicleSafetyPolicy.SPEED_LOCKOUT))
                assertEquals(emptyList<String>(), gateway.ids)
                val audit = requireNotNull(journal.entries.values.single().audit)
                assertEquals(true, audit.denied)
                assertEquals(VehicleSafetyPolicy.SPEED_LOCKOUT, audit.ruleId)
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun safetyAuditAllowsDoorCommandsWhenStationary() = runBlocking {
        withTimeout(TEST_TIMEOUT) {
            val gateway = ImmediateGateway()
            val scope = CoroutineScope(coroutineContext + Job())
            try {
                val queue = VehicleCommandExecutor(
                    gateway,
                    MemoryJournal(),
                    scope,
                    ExecutionPolicy(auditCatalog(), snapshot = { stationarySnapshot() }),
                )

                val receipt = queue.submit(doorRequest(CommandOrigin.WORKFLOW, "door"))

                assertEquals(CommandStatus.SUCCEEDED, receipt.status)
                assertEquals(listOf(receipt.commandId), gateway.ids)
            } finally {
                scope.cancel()
            }
        }
    }

    @Test
    fun recoveryMarksSentUnknownAndQueuedCancelled() = runBlocking {
        val gateway = BlockingGateway()
        val sent = request(CommandOrigin.CHAT, "sent")
        val queued = request(CommandOrigin.WORKFLOW, "queued")
        val journal = MemoryJournal()
        journal.save(CommandRecord(sent, CommandReceipt("sent", CommandStatus.SENT)))
        journal.save(CommandRecord(queued, CommandReceipt("queued", CommandStatus.QUEUED)))
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val queue = VehicleCommandExecutor(gateway, journal, scope)
            assertEquals(CommandStatus.UNKNOWN, queue.submit(sent).status)
            assertEquals(CommandStatus.CANCELLED, queue.submit(queued).status)
            assertEquals(emptyList<String>(), gateway.ids)
        } finally {
            scope.cancel()
        }
    }

    private fun request(origin: CommandOrigin, stepId: String) = CommandRequest(
        CommandKey(origin, "turn", stepId),
        VehicleCommand.CabinTemperature(TEST_TEMPERATURE),
    )

    private fun doorRequest(origin: CommandOrigin, stepId: String) = CommandRequest(
        CommandKey(origin, "turn", stepId),
        VehicleCommand.SetSignal(SignalKey("door_pos_front_left"), SignalValue.Flag(true)),
    )

    private fun auditCatalog() = SignalCatalog(
        listOf(
            SignalDescriptor(SignalKey("vehicle_speed"), "车速", "driving", SignalKind.NUMBER, SignalSpec(unit = "km/h")),
            SignalDescriptor(
                SignalKey("door_pos_front_left"), "主驾车门", "body", SignalKind.FLAG,
                spec = SignalSpec(settable = true),
            ),
        ),
    )

    private fun drivingSnapshot() = VehicleSnapshot(
        1,
        mapOf(SignalKey("vehicle_speed") to VehicleReading(SignalValue.Number(42.0), System.currentTimeMillis())),
    )

    private fun stationarySnapshot() = VehicleSnapshot(
        1,
        mapOf(SignalKey("vehicle_speed") to VehicleReading(SignalValue.Number(0.0), System.currentTimeMillis())),
    )

    private class ImmediateGateway : VehicleCommandGateway {
        val ids = mutableListOf<String>()
        override suspend fun execute(commandId: String, command: VehicleCommand): CommandReceipt {
            ids.add(commandId)
            return CommandReceipt(commandId, CommandStatus.SUCCEEDED)
        }
    }

    private class MemoryJournal : CommandJournal {
        val entries = mutableMapOf<CommandKey, CommandRecord>()
        val queued = listOf("stale", "fresh").associateWith { CompletableDeferred<Unit>() }

        override suspend fun find(key: CommandKey) = entries[key]
        override suspend fun unfinished() = entries.values.filterNot { it.receipt.status.isTerminal }
        override suspend fun save(record: CommandRecord) {
            entries[record.request.key] = record
            if (record.receipt.status == CommandStatus.QUEUED) {
                queued[record.request.key.stepId]?.complete(Unit)
            }
        }
    }

    private class BlockingGateway : VehicleCommandGateway {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val ids = mutableListOf<String>()

        override suspend fun execute(commandId: String, command: VehicleCommand): CommandReceipt {
            ids.add(commandId)
            entered.complete(Unit)
            release.await()
            return CommandReceipt(commandId, CommandStatus.SUCCEEDED)
        }
    }

    private companion object {
        const val TEST_TIMEOUT = 3_000L
        const val TEST_TEMPERATURE = 22
    }
}
