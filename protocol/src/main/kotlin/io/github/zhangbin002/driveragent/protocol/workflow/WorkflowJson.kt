package io.github.zhangbin002.driveragent.protocol.workflow

import io.github.zhangbin002.driveragent.domain.workflow.WorkflowDefinition
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowRunLog
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowStep
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowTrigger
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowTriggerMode
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

object WorkflowJson {
    const val SCHEMA = "workflow.v1"

    fun decodeDefinition(text: String): WorkflowDefinition {
        val root = parseObject(text)
        require(root.string("schema") == SCHEMA) { "Unsupported workflow schema" }
        val trigger = root.obj("trigger")
        val modeName = trigger.string("mode")
        val mode = requireNotNull(WorkflowTriggerMode.entries.find { it.wireName == modeName }) {
            "Unsupported workflow trigger mode '$modeName'"
        }
        val precondition = root.optional("precondition")?.let {
            WorkflowConditionJson.decode(it.asObject("precondition"))
        }
        return WorkflowDefinition(
            root.string("id"), root.int("version"), root.string("name"),
            WorkflowTrigger(mode, WorkflowConditionJson.decode(trigger.obj("condition"))),
            precondition, decodeTask(root.obj("task")),
        )
    }

    fun encodeDefinition(workflow: WorkflowDefinition): String = buildJsonObject {
        put("schema", SCHEMA)
        put("id", workflow.id)
        put("version", workflow.version)
        put("name", workflow.name)
        put("trigger", buildJsonObject {
            put("mode", workflow.trigger.mode.wireName)
            put("condition", WorkflowConditionJson.encode(workflow.trigger.condition))
        })
        workflow.precondition?.let { put("precondition", WorkflowConditionJson.encode(it)) }
        put("task", encodeTask(workflow.steps))
    }.toString()

    fun decodeRunLog(text: String): WorkflowRunLog = WorkflowRunJson.decode(parseObject(text))

    fun encodeRunLog(log: WorkflowRunLog): String = WorkflowRunJson.encode(log).toString()

    private fun decodeTask(task: JsonObject): List<WorkflowStep> = when (task.string("type")) {
        "sequence" -> task.array("steps").mapIndexed { index, step -> decodeStep(step.asObject("step"), index) }
        else -> listOf(decodeStep(task, 0))
    }

    private fun encodeTask(steps: List<WorkflowStep>): JsonObject {
        if (steps.size == 1) return encodeStep(steps.single())
        return buildJsonObject {
            put("type", "sequence")
            put("steps", buildJsonArray { steps.forEach { add(encodeStep(it)) } })
        }
    }

    private fun decodeStep(step: JsonObject, index: Int): WorkflowStep {
        val id = step.optional("id")?.let { step.string("id") } ?: "step-${index + 1}"
        return when (val type = step.string("type")) {
            "command" -> WorkflowStep.Command(id, WorkflowCommandJson.decode(step))
            "check" -> WorkflowStep.Check(id, WorkflowConditionJson.decode(step.obj("condition")))
            "waitState" -> WorkflowStep.WaitState(
                id, WorkflowConditionJson.decode(step.obj("condition")), step.long("timeoutMillis"),
            )
            else -> throw IllegalArgumentException("Unsupported workflow step type '$type'")
        }
    }

    private fun encodeStep(step: WorkflowStep): JsonObject = when (step) {
        is WorkflowStep.Command -> WorkflowCommandJson.encode(step)
        is WorkflowStep.Check -> buildJsonObject {
            put("type", "check")
            put("id", step.id)
            put("condition", WorkflowConditionJson.encode(step.condition))
        }
        is WorkflowStep.WaitState -> buildJsonObject {
            put("type", "waitState")
            put("id", step.id)
            put("condition", WorkflowConditionJson.encode(step.condition))
            put("timeoutMillis", step.timeoutMillis)
        }
    }
}
