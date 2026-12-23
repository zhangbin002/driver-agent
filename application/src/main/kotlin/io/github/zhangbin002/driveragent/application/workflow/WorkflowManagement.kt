package io.github.zhangbin002.driveragent.application.workflow

import io.github.zhangbin002.driveragent.domain.workflow.StoredWorkflow
import io.github.zhangbin002.driveragent.ports.workflow.WorkflowDefinitionReader
import io.github.zhangbin002.driveragent.ports.workflow.WorkflowEntry
import io.github.zhangbin002.driveragent.ports.workflow.WorkflowStore
import io.github.zhangbin002.driveragent.runtime.workflow.WorkflowEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class WorkflowManagement(
    private val store: WorkflowStore,
    engine: WorkflowEngine,
    private val definitionReader: WorkflowDefinitionReader,
) : WorkflowEntry {
    private val updates = Mutex()
    override val workflows = store.workflows
    override val runLogs = store.runLogs
    override val status = engine.status

    override suspend fun setEnabled(workflowId: String, enabled: Boolean): Boolean =
        updates.withLock { store.setEnabled(workflowId, enabled) }

    override suspend fun importDefinition(json: String): String? {
        val definition = try {
            definitionReader.read(json)
        } catch (_: IllegalArgumentException) {
            return "无效的工作流定义"
        }
        val saved = runCatching {
            updates.withLock {
                val previous = store.workflows.first().find { it.definition.id == definition.id }
                store.saveWorkflow(StoredWorkflow(definition, enabled = previous?.enabled == true))
            }
        }
        val failure = saved.exceptionOrNull() ?: return null
        if (failure is CancellationException || failure is Error) throw failure
        return "无法保存工作流"
    }
}
