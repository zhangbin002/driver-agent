package io.github.zhangbin002.driveragent.ports.workflow

import io.github.zhangbin002.driveragent.domain.workflow.WorkflowDefinition

fun interface WorkflowDefinitionReader {
    fun read(json: String): WorkflowDefinition
}
