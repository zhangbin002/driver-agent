package io.github.zhangbin002.driveragent.runtime.workflow

import io.github.zhangbin002.driveragent.domain.workflow.StoredWorkflow
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowDefinition
import io.github.zhangbin002.driveragent.ports.workflow.WorkflowStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

internal class WorkflowRunControl(
    private val definition: WorkflowDefinition,
    private val stopRequested: StateFlow<Boolean>,
    private val store: WorkflowStore,
    private val preconditionMatches: () -> Boolean,
) {
    private val revoked = MutableStateFlow(false)
    val stopping = combine(stopRequested, revoked) { stopped, disabled -> stopped || disabled }
    val isStopping: Boolean get() = stopRequested.value || revoked.value

    fun definitionsChanged(definitions: List<StoredWorkflow>) {
        if (definitions.none { it.enabled && it.definition == definition }) revoked.value = true
    }

    suspend fun canDispatch(): Boolean = isAllowed() && preconditionMatches()

    suspend fun isAllowed(): Boolean {
        if (isStopping) return false
        definitionsChanged(store.workflows.first())
        return !isStopping
    }
}
