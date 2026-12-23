package io.github.zhangbin002.driveragent.domain.workflow

import io.github.zhangbin002.driveragent.domain.vehicle.VehicleChange

enum class WorkflowTriggerMode(val wireName: String) { ENTER_MATCH("enterMatch"), ON_UPDATE("onUpdate") }

data class WorkflowTrigger(val mode: WorkflowTriggerMode, val condition: WorkflowCondition) {
    fun matches(change: VehicleChange, nowMillis: Long, freshnessMillis: Long): Boolean {
        if (condition.matches(change.after, nowMillis, freshnessMillis) != true) return false
        return when (mode) {
            WorkflowTriggerMode.ENTER_MATCH -> condition.signals.any { it in change.changed } &&
                condition.matches(change.before, nowMillis, freshnessMillis) == false
            WorkflowTriggerMode.ON_UPDATE -> condition.signals.any { it in change.updated }
        }
    }
}
