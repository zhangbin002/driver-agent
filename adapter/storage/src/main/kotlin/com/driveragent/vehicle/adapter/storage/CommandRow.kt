package com.driveragent.vehicle.adapter.storage

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import com.driveragent.vehicle.domain.vehicle.CommandKey
import com.driveragent.vehicle.domain.vehicle.CommandOrigin
import com.driveragent.vehicle.domain.vehicle.CommandReceipt
import com.driveragent.vehicle.domain.vehicle.CommandRecord
import com.driveragent.vehicle.domain.vehicle.CommandRequest
import com.driveragent.vehicle.domain.vehicle.CommandStatus

@Entity(
    tableName = "command_journal",
    primaryKeys = ["origin", "run_id", "step_id"],
    indices = [Index("receipt_status")],
)
internal data class CommandRow(
    @Embedded val key: CommandKeyColumns,
    @Embedded(prefix = "command_") val command: CommandColumns,
    @Embedded(prefix = "receipt_") val receipt: ReceiptColumns,
    @Embedded(prefix = "audit_") val audit: AuditColumns?,
)

internal data class CommandKeyColumns(
    val origin: String,
    @ColumnInfo(name = "run_id") val runId: String,
    @ColumnInfo(name = "step_id") val stepId: String,
)

internal data class CommandColumns(
    val kind: String,
    val zone: String?,
    val value: Int,
    @Embedded(prefix = "signal_") val signal: SignalValueColumns? = null,
)

internal data class SignalValueColumns(
    @ColumnInfo(name = "key") val key: String?,
    @ColumnInfo(name = "kind") val kind: String?,
    @ColumnInfo(name = "number") val number: Double?,
    @ColumnInfo(name = "flag") val flag: Boolean?,
)

internal data class ReceiptColumns(val id: String, val status: String, val detail: String)

internal data class AuditColumns(
    val riskLevel: String?,
    val rule: String?,
    val reason: String?,
    val denied: Boolean?,
    @ColumnInfo(name = "decision_snapshot") val decisionSnapshot: String?,
    @ColumnInfo(name = "at_millis") val atMillis: Long?,
)

internal fun CommandRecord.toRow() = CommandRow(
    key = CommandKeyColumns(request.key.origin.toStoredValue(), request.key.runId, request.key.stepId),
    command = request.command.toColumns(),
    receipt = ReceiptColumns(receipt.commandId, receipt.status.toStoredValue(), receipt.detail),
    audit = audit?.toColumns(),
)

internal fun CommandRow.toRecord() = CommandRecord(
    request = CommandRequest(CommandKey(originFromStorage(key.origin), key.runId, key.stepId), command.toCommand()),
    receipt = CommandReceipt(receipt.id, statusFromStorage(receipt.status), receipt.detail),
    audit = audit?.toAuditRecord(),
)

internal fun CommandOrigin.toStoredValue() = when (this) {
    CommandOrigin.CHAT -> "chat"
    CommandOrigin.WORKFLOW -> "workflow"
}

private fun originFromStorage(value: String) = when (value) {
    "chat" -> CommandOrigin.CHAT
    "workflow" -> CommandOrigin.WORKFLOW
    else -> error("Unsupported persisted command origin")
}

internal fun CommandStatus.toStoredValue() = when (this) {
    CommandStatus.QUEUED -> "queued"
    CommandStatus.SENT -> "sent"
    CommandStatus.SUCCEEDED -> "succeeded"
    CommandStatus.FAILED -> "failed"
    CommandStatus.CANCELLED -> "cancelled"
    CommandStatus.UNKNOWN -> "unknown"
}

private fun statusFromStorage(value: String) = when (value) {
    "queued" -> CommandStatus.QUEUED
    "sent" -> CommandStatus.SENT
    "succeeded" -> CommandStatus.SUCCEEDED
    "failed" -> CommandStatus.FAILED
    "cancelled" -> CommandStatus.CANCELLED
    "unknown" -> CommandStatus.UNKNOWN
    else -> error("Unsupported persisted command status")
}
