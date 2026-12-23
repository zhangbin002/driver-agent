package io.github.zhangbin002.driveragent.runtime.workflow

import io.github.zhangbin002.driveragent.domain.vehicle.VehicleChange
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleSnapshot
import io.github.zhangbin002.driveragent.domain.workflow.StoredWorkflow
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowDefinition
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowEngineStatus
import io.github.zhangbin002.driveragent.ports.workflow.WorkflowStore
import io.github.zhangbin002.driveragent.runtime.vehicle.VehicleCommandExecutor
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class WorkflowEngine(
    private val store: WorkflowStore,
    private val changes: Flow<VehicleChange>,
    private val snapshots: StateFlow<VehicleSnapshot?>,
    commandExecutor: VehicleCommandExecutor,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    private val freshnessMillis: Long = DEFAULT_FRESHNESS_MILLIS,
) {
    private val runner = WorkflowRunner(store, snapshots, commandExecutor::submit, nowMillis, freshnessMillis)
    private val recovery = WorkflowRunRecovery(store, commandExecutor::findReceipt, nowMillis)
    private val lifecycle = Mutex()
    private var session: Session? = null
    private val mutableStatus = MutableStateFlow(WorkflowEngineStatus())
    val status: StateFlow<WorkflowEngineStatus> = mutableStatus.asStateFlow()

    init {
        require(freshnessMillis >= 0) { "Signal freshness must not be negative" }
    }

    suspend fun start(scope: CoroutineScope) {
        val current = lifecycle.withLock {
            session?.takeUnless { it.job.isCompleted } ?: beginSession(scope).also { session = it }
        }
        current.observation.ready.await()
    }

    suspend fun stop() = lifecycle.withLock {
        val current = session ?: return@withLock
        current.observation.stopRequested.value = true
        current.job.join()
        session = null
    }

    private fun beginSession(scope: CoroutineScope): Session {
        val observation = Observation()
        val job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                observe(observation)
            } finally {
                mutableStatus.value = WorkflowEngineStatus()
            }
        }
        job.invokeOnCompletion { error ->
            if (error == null) observation.ready.cancel() else observation.ready.completeExceptionally(error)
        }
        return Session(observation, job)
    }

    private suspend fun observe(observation: Observation) = coroutineScope {
        val stateObserver = launch(start = CoroutineStart.UNDISPATCHED) {
            changes.collect { change ->
                observation.ready.await()
                observation.decisions.withLock { dispatch(change, observation, this@coroutineScope) }
            }
        }
        val storeObserver = launch(start = CoroutineStart.UNDISPATCHED) {
            store.workflows.collect { definitions -> updateDefinitions(definitions, observation) }
        }
        observation.stopRequested.first { it }
        stateObserver.cancel()
        storeObserver.cancel()
    }

    private suspend fun updateDefinitions(definitions: List<StoredWorkflow>, observation: Observation) {
        observation.decisions.withLock {
            observation.definitions = definitions
            observation.active.values.forEach { it.definitionsChanged(definitions) }
            if (!observation.ready.isCompleted) {
                recovery.recover(definitions)
                mutableStatus.value = WorkflowEngineStatus(running = true)
                observation.ready.complete(Unit)
            }
        }
    }

    private fun dispatch(change: VehicleChange, observation: Observation, scope: CoroutineScope) {
        if (observation.stopRequested.value || snapshots.value == null) return
        val now = nowMillis()
        for (stored in observation.definitions) {
            val definition = stored.definition
            if (stored.enabled && canStart(definition, change, now)) startRun(definition, observation, scope)
        }
    }

    private fun canStart(definition: WorkflowDefinition, change: VehicleChange, now: Long): Boolean =
        definition.id !in status.value.activeWorkflowIds &&
            definition.trigger.matches(change, now, freshnessMillis) &&
            preconditionMatches(definition, change.after, now)

    private fun preconditionMatches(definition: WorkflowDefinition, snapshot: VehicleSnapshot, now: Long): Boolean {
        val condition = definition.precondition ?: return true
        return condition.matches(snapshot, now, freshnessMillis) == true
    }

    private fun startRun(definition: WorkflowDefinition, observation: Observation, scope: CoroutineScope) {
        val control = WorkflowRunControl(definition, observation.stopRequested, store) {
            val snapshot = snapshots.value ?: return@WorkflowRunControl false
            preconditionMatches(definition, snapshot, nowMillis())
        }
        observation.active[definition.id] = control
        mutableStatus.update { it.copy(activeWorkflowIds = it.activeWorkflowIds + definition.id) }
        scope.launch { runner.run(definition, control) }.invokeOnCompletion {
            observation.active.remove(definition.id)
            mutableStatus.update { it.copy(activeWorkflowIds = it.activeWorkflowIds - definition.id) }
        }
    }

    private class Observation {
        val stopRequested = MutableStateFlow(false)
        val ready = CompletableDeferred<Unit>()
        val decisions = Mutex()
        var definitions = emptyList<StoredWorkflow>()
        val active = ConcurrentHashMap<String, WorkflowRunControl>()
    }

    private data class Session(val observation: Observation, val job: Job)

    private companion object {
        const val DEFAULT_FRESHNESS_MILLIS = 30_000L
    }
}
