package com.driveragent.vehicle.domain.vehicle

enum class CommandRiskLevel { LOW, MEDIUM, HIGH }

sealed interface AuditVerdict {
    data object Allow : AuditVerdict
    data class Deny(val ruleId: String, val reason: String) : AuditVerdict
}

data class AuditRecord(
    val riskLevel: CommandRiskLevel,
    val ruleId: String?,
    val reason: String? = null,
    val denied: Boolean,
    val decisionSnapshot: Map<SignalKey, SignalValue>,
    val atMillis: Long,
)
