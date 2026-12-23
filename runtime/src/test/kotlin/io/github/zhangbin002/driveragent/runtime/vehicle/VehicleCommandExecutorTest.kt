package io.github.zhangbin002.driveragent.runtime.vehicle

import io.github.zhangbin002.driveragent.domain.vehicle.CommandKey
import io.github.zhangbin002.driveragent.domain.vehicle.CommandOrigin
import io.github.zhangbin002.driveragent.domain.vehicle.CommandReceipt
import io.github.zhangbin002.driveragent.domain.vehicle.CommandRecord
import io.github.zhangbin002.driveragent.domain.vehicle.CommandRequest
import io.github.zhangbin002.driveragent.domain.vehicle.CommandStatus
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleCommand
import io.github.zhangbin002.driveragent.ports.storage.CommandJournal
import io.github.zhangbin002.driveragent.ports.vehicle.VehicleCommandGateway
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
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

    private class MemoryJournal : CommandJournal {
        private val entries = mutableMapOf<CommandKey, CommandRecord>()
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
