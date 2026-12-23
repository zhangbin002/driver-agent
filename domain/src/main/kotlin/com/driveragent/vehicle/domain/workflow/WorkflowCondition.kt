package com.driveragent.vehicle.domain.workflow

import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalValue
import com.driveragent.vehicle.domain.vehicle.VehicleSnapshot

enum class WorkflowOperator(val wireName: String) {
    EQUALS("equals"),
    LESS_THAN("lessThan"),
    GREATER_THAN("greaterThan"),
}

enum class WorkflowJunction(val wireName: String) { AND("and"), OR("or") }

sealed interface WorkflowCondition {
    val signals: Set<SignalKey>

    /** Null denotes a condition that cannot be determined from the available fresh readings. */
    fun matches(snapshot: VehicleSnapshot, nowMillis: Long, freshnessMillis: Long): Boolean?

    data class Comparison(
        val signal: SignalKey,
        val operator: WorkflowOperator,
        val value: SignalValue,
    ) : WorkflowCondition {
        override val signals = setOf(signal)

        init {
            when (value) {
                is SignalValue.Flag -> require(operator == WorkflowOperator.EQUALS) {
                    "Flag conditions require equality"
                }
                is SignalValue.Number -> require(value.value.isFinite()) {
                    "Numeric conditions require a finite value"
                }
            }
        }

        override fun matches(snapshot: VehicleSnapshot, nowMillis: Long, freshnessMillis: Long): Boolean? {
            val current = snapshot.currentValue(signal, nowMillis, freshnessMillis)
            return when (value) {
                is SignalValue.Flag -> (current as? SignalValue.Flag)?.let { it.value == value.value }
                is SignalValue.Number -> (current as? SignalValue.Number)?.value
                    ?.takeIf { it.isFinite() }?.let { compare(it, value.value) }
            }
        }

        private fun compare(current: Double, expected: Double): Boolean = when (operator) {
            WorkflowOperator.EQUALS -> current == expected
            WorkflowOperator.LESS_THAN -> current < expected
            WorkflowOperator.GREATER_THAN -> current > expected
        }
    }

    data class Group(val operator: WorkflowJunction, val conditions: List<WorkflowCondition>) : WorkflowCondition {
        init {
            require(conditions.isNotEmpty()) { "Condition group must not be empty" }
        }

        override val signals: Set<SignalKey> = conditions.flatMap { it.signals }.toSet()

        override fun matches(snapshot: VehicleSnapshot, nowMillis: Long, freshnessMillis: Long): Boolean? {
            val decisive = operator == WorkflowJunction.OR
            var unknown = false
            for (condition in conditions) {
                val result = condition.matches(snapshot, nowMillis, freshnessMillis)
                if (result == decisive) return decisive
                if (result == null) unknown = true
            }
            return if (unknown) null else !decisive
        }
    }

    companion object {
        operator fun invoke(signal: SignalKey, operator: WorkflowOperator, value: SignalValue): Comparison =
            Comparison(signal, operator, value)
    }
}
