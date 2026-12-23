package io.github.zhangbin002.driveragent.runtime.workflow

import io.github.zhangbin002.driveragent.domain.vehicle.CommandKey
import io.github.zhangbin002.driveragent.domain.vehicle.CommandReceipt
import io.github.zhangbin002.driveragent.domain.vehicle.CommandRecord
import io.github.zhangbin002.driveragent.domain.vehicle.CommandStatus
import io.github.zhangbin002.driveragent.domain.vehicle.SeatZone
import io.github.zhangbin002.driveragent.domain.vehicle.SignalValue
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleChange
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleCommand
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleReading
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleSignal
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleSnapshot
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleStateEvent
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleStateReducer
import io.github.zhangbin002.driveragent.domain.workflow.StoredWorkflow
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowCondition
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowDefinition
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowOperator
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunLog
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunStatus
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStep
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowTrigger
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowTriggerMode
import io.github.zhangbin002.driveragent.ports.storage.CommandJournal
import io.github.zhangbin002.driveragent.ports.vehicle.VehicleCommandGateway
import io.github.zhangbin002.driveragent.ports.workflow.WorkflowStore
import io.github.zhangbin002.driveragent.runtime.vehicle.VehicleCommandExecutor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield

private const val NOW = 50_000L

internal val mildTemperature = WorkflowCondition(
    VehicleSignal.CABIN_TEMPERATURE, WorkflowOperator.GREATER_THAN, SignalValue.Number(15.0),
)

internal fun workflow(id: String, vararg steps: WorkflowStep) = WorkflowDefinition(
    id, 1, id,
    WorkflowTrigger(
        WorkflowTriggerMode.ENTER_MATCH,
        WorkflowCondition(VehicleSignal.PASSENGER_OCCUPIED, WorkflowOperator.EQUALS, SignalValue.Flag(true)),
    ),
    null, steps.toList(),
)

internal fun seatHeat() = WorkflowStep.Command("heat", VehicleCommand.SeatHeating(SeatZone.PASSENGER, 2))

internal fun waitForTemperature(timeoutMillis: Long = 5_000) =
    WorkflowStep.WaitState("wait", mildTemperature, timeoutMillis)

internal suspend fun withWorkflowRig(
    blockGateway: Boolean = false,
    block: suspend (WorkflowRig) -> Unit,
) = coroutineScope {
    val rig = WorkflowRig(this, blockGateway)
    try {
        block(rig)
    } finally {
        coroutineContext.job.cancelChildren()
    }
}

internal class WorkflowRig(private val scope: CoroutineScope, blockGateway: Boolean) {
    private val snapshots = MutableStateFlow<VehicleSnapshot?>(null)
    private val changes = MutableSharedFlow<VehicleChange>()
    val store = MemoryWorkflowStore()
    val journal = MemoryCommandJournal()
    val sent = mutableListOf<VehicleCommand>()
    val commandSent = CompletableDeferred<String>()
    val gatewayResult = CompletableDeferred<CommandReceipt>()
    private val gateway = object : VehicleCommandGateway {
        override suspend fun execute(commandId: String, command: VehicleCommand): CommandReceipt {
            sent.add(command)
            commandSent.complete(commandId)
            return if (blockGateway) gatewayResult.await() else CommandReceipt(commandId, CommandStatus.SUCCEEDED)
        }
    }
    private val queue = VehicleCommandExecutor(gateway, journal, scope)
    val engine = WorkflowEngine(store, changes, snapshots, queue, nowMillis = { NOW })

    suspend fun start(vararg definitions: WorkflowDefinition) {
        definitions.forEach { store.saveWorkflow(StoredWorkflow(it, enabled = true)) }
        engine.start(scope)
    }

    fun baseline(occupied: Boolean?, temperature: Double? = null) {
        val readings = buildMap {
            occupied?.let { put(VehicleSignal.PASSENGER_OCCUPIED, VehicleReading(SignalValue.Flag(it), NOW)) }
            temperature?.let { put(VehicleSignal.CABIN_TEMPERATURE, VehicleReading(SignalValue.Number(it), NOW)) }
        }
        snapshots.value = VehicleSnapshot(1, readings)
    }

    suspend fun occupancy(value: Boolean) = delta(
        mapOf(VehicleSignal.PASSENGER_OCCUPIED to VehicleReading(SignalValue.Flag(value), NOW)),
    )

    suspend fun temperature(value: Double, atMillis: Long = NOW) = delta(
        mapOf(VehicleSignal.CABIN_TEMPERATURE to VehicleReading(SignalValue.Number(value), atMillis)),
    )

    suspend fun delta(readings: Map<VehicleSignal, VehicleReading>) {
        val previous = snapshots.value ?: return
        val event = VehicleStateEvent.Delta(previous.version + 1, readings)
        val change = requireNotNull(VehicleStateReducer.apply(previous, event))
        snapshots.value = change.after
        changes.emit(change)
        yield()
    }

    suspend fun awaitWaitSubscription() = withTimeout(1000) {
        snapshots.subscriptionCount.first { it > 0 }
    }

    suspend fun awaitRuns(count: Int): List<WorkflowRunLog> = withTimeout(2000) {
        val logs = store.logs.map { logs -> logs.values.filter { it.status != WorkflowRunStatus.RUNNING } }
            .first { it.size == count }
        engine.status.first { it.activeWorkflowIds.none(logs.map { it.workflowId }::contains) }
        logs
    }

    fun runStatuses() = store.logs.value.values.map { it.status }

    suspend fun awaitQueuedCommands(count: Int) = withTimeout(1000) {
        journal.records.first { it.size == count }
    }
}

internal class MemoryWorkflowStore : WorkflowStore {
    override val workflows = MutableStateFlow(emptyList<StoredWorkflow>())
    val logs = MutableStateFlow(emptyMap<String, WorkflowRunLog>())
    override val runLogs = logs.map { it.values.toList() }

    override suspend fun saveWorkflow(workflow: StoredWorkflow) {
        workflows.value = workflows.value.filterNot { it.definition.id == workflow.definition.id } + workflow
    }

    override suspend fun setEnabled(workflowId: String, enabled: Boolean): Boolean {
        val previous = workflows.value.find { it.definition.id == workflowId } ?: return false
        saveWorkflow(previous.copy(enabled = enabled))
        return true
    }

    override suspend fun saveRunLog(log: WorkflowRunLog) {
        logs.value = logs.value + (log.runId to log)
    }
}

internal class MemoryCommandJournal : CommandJournal {
    val records = MutableStateFlow(emptyMap<CommandKey, CommandRecord>())

    override suspend fun find(key: CommandKey): CommandRecord? = records.value[key]

    override suspend fun save(record: CommandRecord) {
        records.value = records.value + (record.request.key to record)
    }

    override suspend fun unfinished(): List<CommandRecord> =
        records.value.values.filterNot { it.receipt.status.isTerminal }
}
