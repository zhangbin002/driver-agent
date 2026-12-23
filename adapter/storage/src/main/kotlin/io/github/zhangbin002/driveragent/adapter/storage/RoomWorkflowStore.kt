package io.github.zhangbin002.driveragent.adapter.storage

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.InvalidationTracker
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import io.github.zhangbin002.driveragent.domain.workflow.StoredWorkflow
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunLog
import io.github.zhangbin002.driveragent.ports.workflow.WorkflowStore
import io.github.zhangbin002.driveragent.protocol.workflow.WorkflowJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

internal class RoomWorkflowStore(database: DriverAgentDatabase) : WorkflowStore {
    private val dao = database.workflows()
    private val tracker = database.invalidationTracker

    override val workflows: Flow<List<StoredWorkflow>> = tracker.observeTable("workflows") {
        dao.workflows().map { StoredWorkflow(WorkflowJson.decodeDefinition(it.definitionJson), it.enabled) }
    }

    override val runLogs: Flow<List<WorkflowRunLog>> = tracker.observeTable("workflow_run_logs") {
        dao.runLogs().map { WorkflowJson.decodeRunLog(it.logJson) }
    }

    override suspend fun saveWorkflow(workflow: StoredWorkflow) = withContext(Dispatchers.IO) {
        val definition = workflow.definition
        dao.saveWorkflow(WorkflowRow(definition.id, WorkflowJson.encodeDefinition(definition), workflow.enabled))
    }

    override suspend fun setEnabled(workflowId: String, enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        dao.setEnabled(workflowId, enabled) > 0
    }

    override suspend fun saveRunLog(log: WorkflowRunLog) = withContext(Dispatchers.IO) {
        dao.saveRunLog(WorkflowRunRow(log.runId, log.timing.startedAtMillis, WorkflowJson.encodeRunLog(log)))
    }
}

private fun <T> InvalidationTracker.observeTable(table: String, read: () -> T): Flow<T> = callbackFlow {
    val observer = object : InvalidationTracker.Observer(table) {
        override fun onInvalidated(tables: Set<String>) {
            trySend(Unit)
        }
    }
    addObserver(observer)
    try {
        trySend(Unit)
        awaitClose()
    } finally {
        removeObserver(observer)
    }
}.buffer(Channel.CONFLATED).map { read() }.distinctUntilChanged().flowOn(Dispatchers.IO)

@Dao
internal interface WorkflowDao {
    @Query("SELECT * FROM workflows ORDER BY id")
    fun workflows(): List<WorkflowRow>

    @Query("SELECT * FROM workflow_run_logs ORDER BY started_at_millis DESC, run_id DESC")
    fun runLogs(): List<WorkflowRunRow>

    @Upsert
    fun saveWorkflow(row: WorkflowRow)

    @Query("UPDATE workflows SET enabled = :enabled WHERE id = :workflowId")
    fun setEnabled(workflowId: String, enabled: Boolean): Int

    @Upsert
    fun saveRunLog(row: WorkflowRunRow)
}

@Entity(tableName = "workflows")
internal data class WorkflowRow(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "definition_json") val definitionJson: String,
    val enabled: Boolean,
)

@Entity(tableName = "workflow_run_logs", indices = [Index("started_at_millis", "run_id")])
internal data class WorkflowRunRow(
    @PrimaryKey @ColumnInfo(name = "run_id") val runId: String,
    @ColumnInfo(name = "started_at_millis") val startedAtMillis: Long,
    @ColumnInfo(name = "log_json") val logJson: String,
)
