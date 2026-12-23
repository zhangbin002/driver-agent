package io.github.zhangbin002.driveragent.protocol.workflow

import io.github.zhangbin002.driveragent.domain.vehicle.SignalValue
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleSignal
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowCondition
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowJunction
import io.github.zhangbin002.driveragent.domain.workflow.WorkflowOperator
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.put

internal object WorkflowConditionJson {
    private const val MAX_NESTING = 32

    fun decode(condition: JsonObject, depth: Int = 0): WorkflowCondition {
        require(depth <= MAX_NESTING) { "Workflow condition is nested too deeply" }
        val operator = condition.string("operator")
        val junction = WorkflowJunction.entries.find { it.wireName == operator }
        return if (junction == null) decodeComparison(condition, operator) else WorkflowCondition.Group(
            junction, condition.array("conditions").map { decode(it.asObject("condition"), depth + 1) },
        )
    }

    private fun decodeComparison(condition: JsonObject, operatorName: String): WorkflowCondition {
        val signalName = condition.string("signal")
        val signal = requireNotNull(VehicleSignal.fromWireName(signalName)) { "Unknown signal '$signalName'" }
        val operator = requireNotNull(WorkflowOperator.entries.find { it.wireName == operatorName }) {
            "Unknown workflow operator '$operatorName'"
        }
        val value = condition.primitive("value").takeUnless { it.isString }
            ?: throw IllegalArgumentException("Condition value must be a boolean or number")
        return WorkflowCondition(signal, operator, decodeSignalValue(value))
    }

    private fun decodeSignalValue(value: JsonPrimitive): SignalValue {
        value.booleanOrNull?.let { return SignalValue.Flag(it) }
        value.doubleOrNull?.let { return SignalValue.Number(it) }
        throw IllegalArgumentException("Condition value must be a boolean or number")
    }

    fun encode(condition: WorkflowCondition): JsonObject = when (condition) {
        is WorkflowCondition.Comparison -> encodeComparison(condition)
        is WorkflowCondition.Group -> buildJsonObject {
            put("operator", condition.operator.wireName)
            put("conditions", buildJsonArray { condition.conditions.forEach { add(encode(it)) } })
        }
    }

    private fun encodeComparison(condition: WorkflowCondition.Comparison): JsonObject = buildJsonObject {
        put("signal", condition.signal.wireName)
        put("operator", condition.operator.wireName)
        when (val value = condition.value) {
            is SignalValue.Flag -> put("value", value.value)
            is SignalValue.Number -> put("value", value.value)
        }
    }
}
