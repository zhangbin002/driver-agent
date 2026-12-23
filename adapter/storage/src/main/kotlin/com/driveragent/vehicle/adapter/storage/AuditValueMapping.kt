package com.driveragent.vehicle.adapter.storage

import com.driveragent.vehicle.domain.vehicle.AuditRecord
import com.driveragent.vehicle.domain.vehicle.CommandRiskLevel
import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalValue

internal fun AuditRecord.toColumns() = AuditColumns(
    riskLevel.name,
    ruleId,
    reason,
    denied,
    encodeSnapshot(decisionSnapshot),
    atMillis,
)

internal fun AuditColumns.toAuditRecord() = AuditRecord(
    riskLevelFromStorage(requireNotNull(riskLevel) { "Persisted audit lacks a risk level" }),
    rule,
    reason,
    denied ?: false,
    decodeSnapshot(decisionSnapshot),
    atMillis ?: 0L,
)

private fun encodeSnapshot(snapshot: Map<SignalKey, SignalValue>): String =
    snapshot.entries.joinToString(";") { (key, value) -> "${key.wireName}=${value.toText()}" }

private fun decodeSnapshot(text: String?): Map<SignalKey, SignalValue> {
    if (text.isNullOrEmpty()) return emptyMap()
    return text.split(';').filter(String::isNotEmpty).mapNotNull { entry ->
        val separator = entry.indexOf('=')
        if (separator <= 0) return@mapNotNull null
        val key = SignalKey(entry.substring(0, separator))
        val raw = entry.substring(separator + 1)
        key to when (raw) {
            "true", "false" -> SignalValue.Flag(raw.toBoolean())
            else -> SignalValue.Number(raw.toDoubleOrNull() ?: return@mapNotNull null)
        }
    }.toMap()
}

private fun SignalValue.toText() = when (this) {
    is SignalValue.Flag -> value.toString()
    is SignalValue.Number -> value.toString()
}

private fun riskLevelFromStorage(value: String) = when (value) {
    "LOW" -> CommandRiskLevel.LOW
    "MEDIUM" -> CommandRiskLevel.MEDIUM
    "HIGH" -> CommandRiskLevel.HIGH
    else -> error("Unsupported persisted risk level")
}
