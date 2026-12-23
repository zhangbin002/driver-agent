package com.driveragent.vehicle.app.bootstrap

import android.content.res.AssetManager
import com.driveragent.vehicle.domain.workflow.StoredWorkflow
import com.driveragent.vehicle.ports.workflow.WorkflowStore
import com.driveragent.vehicle.protocol.workflow.WorkflowJson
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
