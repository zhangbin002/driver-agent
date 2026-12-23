package io.github.zhangbin002.driveragent.app.bootstrap

import android.content.res.AssetManager
import io.github.zhangbin002.driveragent.domain.workflow.StoredWorkflow
import io.github.zhangbin002.driveragent.ports.workflow.WorkflowStore
import io.github.zhangbin002.driveragent.protocol.workflow.WorkflowJson
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal class WorkflowDefaults(private val assets: AssetManager, private val store: WorkflowStore) {
    private val lock = Mutex()

    suspend fun load() = lock.withLock {
        val installed = store.workflows.first().map { it.definition.id }.toMutableSet()
        for (name in assets.list("workflows").orEmpty().filter { it.endsWith(".json") }) {
            val text = assets.open("workflows/$name").bufferedReader().use { it.readText() }
            val definition = WorkflowJson.decodeDefinition(text)
            if (installed.add(definition.id)) store.saveWorkflow(StoredWorkflow(definition, enabled = false))
        }
    }
}
