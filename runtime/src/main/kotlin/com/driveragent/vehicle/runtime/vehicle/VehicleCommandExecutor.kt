package com.driveragent.vehicle.runtime.vehicle

import com.driveragent.vehicle.domain.vehicle.AuditRecord
import com.driveragent.vehicle.domain.vehicle.CommandKey
import com.driveragent.vehicle.domain.vehicle.CommandReceipt
import com.driveragent.vehicle.domain.vehicle.CommandRecord
import com.driveragent.vehicle.domain.vehicle.CommandRequest
import com.driveragent.vehicle.domain.vehicle.CommandStatus
import com.driveragent.vehicle.domain.vehicle.ExecutionPolicy
import com.driveragent.vehicle.domain.vehicle.VehicleCommand
import com.driveragent.vehicle.domain.vehicle.VehicleRules
import com.driveragent.vehicle.domain.vehicle.VehicleSafetyPolicy
import com.driveragent.vehicle.ports.storage.CommandJournal
import com.driveragent.vehicle.ports.vehicle.VehicleCommandGateway
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.completeWith
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

class VehicleCommandExecutor(
    private val gateway: VehicleCommandGateway,
    private val journal: CommandJournal,
    scope: CoroutineScope,
    private val policy: ExecutionPolicy = ExecutionPolicy(),
    capacity: Int = DEFAULT_QUEUE_CAPACITY,
    private val timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS,
) {
    private val queue = Channel<QueuedCommand>(capacity)
    private val lock = Mutex()
    private val inFlight = mutableMapOf<CommandKey, QueuedCommand>()
    private val recovery = CompletableDeferred<Unit>()
    private val auditor = CommandAuditor(policy)

    init {
        scope.launch {
            try {
                recoverUnfinished()
                recovery.complete(Unit)
                for (next in queue) executeQueued(next)
            } finally {
                queue.close()
                recovery.cancel()
                withContext(NonCancellable) {
                    lock.withLock { inFlight.values.forEach { it.result.cancel() } }
                }
            }
        }
    }

    suspend fun submit(request: CommandRequest, isAllowed: suspend () -> Boolean = { true }): CommandReceipt {
        recovery.await()
        val caller = currentCoroutineContext()[Job]
        val result = lock.withLock {
            withContext(NonCancellable) { admit(request, caller, isAllowed) }
        }
        return result.await()
    }

    suspend fun findReceipt(key: CommandKey): CommandReceipt? {
        recovery.await()
        return journal.find(key)?.receipt
    }

    private suspend fun admit(
        request: CommandRequest,
        caller: Job?,
        isAllowed: suspend () -> Boolean,
    ): CompletableDeferred<CommandReceipt> {
        val pending = inFlight[request.key]
        if (pending != null) return pending.result
        val previous = journal.find(request.key)
        if (previous != null) return CompletableDeferred(previous.receipt)
        val next = QueuedCommand(request, UUID.randomUUID().toString(), caller, isAllowed)
        store(next, CommandStatus.QUEUED)
        inFlight[request.key] = next
        if (queue.trySend(next).isFailure) {
            inFlight.remove(request.key)
            next.result.complete(store(next, CommandStatus.FAILED, "Command queue is full or stopped"))
        }
        return next.result
    }

    private suspend fun executeQueued(next: QueuedCommand) {
        val outcome = runCatching {
            val receipt = evaluate(next)
            journal.save(CommandRecord(next.request, receipt, next.audit))
            receipt
        }
        val failure = outcome.exceptionOrNull()
        lock.withLock { inFlight.remove(next.request.key) }
        if (failure is CancellationException || failure is Error) {
            next.result.completeExceptionally(failure)
            throw failure
        }
        next.result.completeWith(outcome)
    }

    private suspend fun evaluate(next: QueuedCommand): CommandReceipt {
        val error = VehicleRules.validationError(next.request.command, policy.catalog)
        if (error != null) return CommandReceipt(next.id, CommandStatus.FAILED, error)
        val audit = auditor.audit(next.request.command).also { next.audit = it }
        if (audit.denied) return auditor.denial(next.id, audit)
        if (!next.isAuthorized()) return cancelled(next)
        store(next, CommandStatus.SENT)
        if (!next.isAuthorized()) return cancelled(next)
        return dispatch(next)
    }

    private suspend fun QueuedCommand.isAuthorized(): Boolean =
        caller?.isActive != false && allowed() && caller?.isActive != false

    private fun cancelled(next: QueuedCommand) =
        CommandReceipt(next.id, CommandStatus.CANCELLED, "Command is no longer authorized")

    private suspend fun dispatch(next: QueuedCommand): CommandReceipt {
        val outcome = runCatching {
            withTimeoutOrNull(timeoutMillis) { gateway.execute(next.id, next.request.command) }
        }
        val failure = outcome.exceptionOrNull()
        if (failure is CancellationException || failure is Error) throw failure
        val receipt = outcome.getOrNull()
        return receipt?.takeIf { it.commandId == next.id && it.status.isTerminal }
            ?: CommandReceipt(next.id, CommandStatus.UNKNOWN, "No matching final vehicle receipt")
    }

    private suspend fun recoverUnfinished() {
        journal.unfinished().forEach { record ->
            val status = when (record.receipt.status) {
                CommandStatus.SENT -> CommandStatus.UNKNOWN
                else -> CommandStatus.CANCELLED
            }
            val receipt = record.receipt.copy(status = status, detail = "Interrupted by previous process")
            journal.save(record.copy(receipt = receipt))
        }
    }

    private suspend fun store(next: QueuedCommand, status: CommandStatus, detail: String = ""): CommandReceipt {
        val receipt = CommandReceipt(next.id, status, detail)
        journal.save(CommandRecord(next.request, receipt, next.audit))
        return receipt
    }

    private class QueuedCommand(
        val request: CommandRequest,
        val id: String,
        val caller: Job?,
        val allowed: suspend () -> Boolean,
        val result: CompletableDeferred<CommandReceipt> = CompletableDeferred(),
    ) {
        var audit: AuditRecord? = null
    }

    private companion object {
        const val DEFAULT_QUEUE_CAPACITY = 32
        const val DEFAULT_TIMEOUT_MILLIS = 5_000L
    }
}

private class CommandAuditor(private val policy: ExecutionPolicy) {
    suspend fun audit(command: VehicleCommand): AuditRecord {
        val snapshot = policy.snapshot()
        val verdict = VehicleSafetyPolicy.audit(command, snapshot, policy.nowMillis())
        return VehicleSafetyPolicy.record(command, snapshot, verdict, policy.nowMillis())
    }

    fun denial(commandId: String, audit: AuditRecord) = CommandReceipt(
        commandId,
        CommandStatus.FAILED,
        "Denied by safety rule ${audit.ruleId}: ${audit.reason}",
    )
}
