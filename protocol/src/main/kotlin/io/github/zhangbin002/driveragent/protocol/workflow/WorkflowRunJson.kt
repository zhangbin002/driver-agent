package io.github.zhangbin002.driveragent.protocol.workflow

import io.github.zhangbin002.driveragent.domain.vehicle.CommandReceipt
import io.github.zhangbin002.driveragent.domain.vehicle.CommandStatus
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunLog
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunStatus
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunTiming
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStepLog
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStepStatus
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal object WorkflowRunJson {
    private const val SCHEMA = "workflow.run.v1"

    fun decode(root: JsonObject): WorkflowRunLog {
        require(root.string("schema") == SCHEMA) { "Unsupported workflow run-log schema" }
        return WorkflowRunLog(
            root.string("runId"), root.string("workflowId"), root.int("workflowVersion"),
            decodeTiming(root),
            WorkflowRunStatus.valueOf(root.string("status")),
            root.array("steps").map { decodeStep(it.asObject("step log")) },
        )
    }

    fun encode(log: WorkflowRunLog): JsonObject = buildJsonObject {
        put("schema", SCHEMA)
        put("runId", log.runId)
        put("workflowId", log.workflowId)
        put("workflowVersion", log.workflowVersion)
        put("startedAtMillis", log.timing.startedAtMillis)
        log.timing.finishedAtMillis?.let { put("finishedAtMillis", it) }
        if (log.timing.interrupted) put("interrupted", true)
        put("status", log.status.name)
        put("steps", buildJsonArray { log.steps.forEach { add(encodeStep(it)) } })
    }

    private fun decodeTiming(root: JsonObject): WorkflowRunTiming {
        val finished = root.optional("finishedAtMillis")?.let { root.long("finishedAtMillis") }
        val interrupted = root.optional("interrupted")?.let {
            val flag = root.primitive("interrupted").takeUnless { it.isString }?.booleanOrNull
            requireNotNull(flag) { "'interrupted' must be a boolean" }
        } ?: false
        return WorkflowRunTiming(root.long("startedAtMillis"), finished, interrupted)
    }

    private fun decodeStep(step: JsonObject): WorkflowStepLog = WorkflowStepLog(
        step.string("stepId"), WorkflowStepStatus.valueOf(step.string("status")),
        step.optional("receipt")?.let { decodeReceipt(it.asObject("receipt")) },
        step.optional("detail")?.let { step.string("detail") },
    )

    private fun encodeStep(step: WorkflowStepLog): JsonObject = buildJsonObject {
        put("stepId", step.stepId)
        put("status", step.status.name)
        step.receipt?.let { put("receipt", encodeReceipt(it)) }
        step.detail?.let { put("detail", it) }
    }

    private fun decodeReceipt(receipt: JsonObject): CommandReceipt = CommandReceipt(
        receipt.string("commandId"), CommandStatus.valueOf(receipt.string("status")), receipt.string("detail"),
    )

    private fun encodeReceipt(receipt: CommandReceipt): JsonObject = buildJsonObject {
        put("commandId", receipt.commandId)
        put("status", receipt.status.name)
        put("detail", receipt.detail)
    }
}
