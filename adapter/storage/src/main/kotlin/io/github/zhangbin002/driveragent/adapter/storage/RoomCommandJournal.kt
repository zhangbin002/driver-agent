package io.github.zhangbin002.driveragent.adapter.storage

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Query
import androidx.room.Upsert
import io.github.zhangbin002.driveragent.domain.vehicle.CommandKey
import io.github.zhangbin002.driveragent.domain.vehicle.CommandOrigin
import io.github.zhangbin002.driveragent.domain.vehicle.CommandReceipt
import io.github.zhangbin002.driveragent.domain.vehicle.CommandRecord
import io.github.zhangbin002.driveragent.domain.vehicle.CommandRequest
import io.github.zhangbin002.driveragent.domain.vehicle.CommandStatus
import io.github.zhangbin002.driveragent.domain.vehicle.SeatZone
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleCommand
import io.github.zhangbin002.driveragent.ports.storage.CommandJournal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class RoomCommandJournal(private val dao: CommandDao) : CommandJournal {
    override suspend fun find(key: CommandKey): CommandRecord? = withContext(Dispatchers.IO) {
        dao.find(key.origin.toStoredValue(), key.runId, key.stepId)?.toRecord()
    }

    override suspend fun save(record: CommandRecord) = withContext(Dispatchers.IO) {
        dao.upsert(record.toRow())
    }

    override suspend fun unfinished(): List<CommandRecord> = withContext(Dispatchers.IO) {
        dao.unfinished(CommandStatus.QUEUED.toStoredValue(), CommandStatus.SENT.toStoredValue())
            .map(CommandRow::toRecord)
    }
}

@Dao
internal interface CommandDao {
    @Query("SELECT * FROM command_journal WHERE origin = :origin AND run_id = :runId AND step_id = :stepId")
    fun find(origin: String, runId: String, stepId: String): CommandRow?

    @Upsert
    fun upsert(row: CommandRow)

    @Query("SELECT * FROM command_journal WHERE receipt_status IN (:queued, :sent) ORDER BY origin, run_id, step_id")
    fun unfinished(queued: String, sent: String): List<CommandRow>
}

@Entity(
    tableName = "command_journal",
    primaryKeys = ["origin", "run_id", "step_id"],
    indices = [Index("receipt_status")],
)
internal data class CommandRow(
    @Embedded val key: CommandKeyColumns,
    @Embedded(prefix = "command_") val command: CommandColumns,
    @Embedded(prefix = "receipt_") val receipt: ReceiptColumns,
)

internal data class CommandKeyColumns(
    val origin: String,
    @ColumnInfo(name = "run_id") val runId: String,
    @ColumnInfo(name = "step_id") val stepId: String,
)

internal data class CommandColumns(val kind: String, val zone: String?, val value: Int)

internal data class ReceiptColumns(val id: String, val status: String, val detail: String)

internal fun CommandRecord.toRow() = CommandRow(
    key = CommandKeyColumns(request.key.origin.toStoredValue(), request.key.runId, request.key.stepId),
    command = request.command.toColumns(),
    receipt = ReceiptColumns(receipt.commandId, receipt.status.toStoredValue(), receipt.detail),
)

internal fun CommandRow.toRecord() = CommandRecord(
    request = CommandRequest(CommandKey(originFromStorage(key.origin), key.runId, key.stepId), command.toCommand()),
    receipt = CommandReceipt(receipt.id, statusFromStorage(receipt.status), receipt.detail),
)

private fun VehicleCommand.toColumns() = when (this) {
    is VehicleCommand.CabinTemperature -> CommandColumns("cabin_temperature", null, celsius)
    is VehicleCommand.SeatHeating -> CommandColumns("seat_heating", zone.toStoredValue(), level)
}

private fun CommandColumns.toCommand(): VehicleCommand = when (kind) {
    "cabin_temperature" -> VehicleCommand.CabinTemperature(value)
    "seat_heating" -> VehicleCommand.SeatHeating(zoneFromStorage(zone), value)
    else -> error("Unsupported persisted command kind")
}

private fun CommandOrigin.toStoredValue() = when (this) {
    CommandOrigin.CHAT -> "chat"
    CommandOrigin.WORKFLOW -> "workflow"
}

private fun originFromStorage(value: String) = when (value) {
    "chat" -> CommandOrigin.CHAT
    "workflow" -> CommandOrigin.WORKFLOW
    else -> error("Unsupported persisted command origin")
}

private fun SeatZone.toStoredValue() = when (this) {
    SeatZone.DRIVER -> "driver"
    SeatZone.PASSENGER -> "passenger"
}

private fun zoneFromStorage(value: String?) = when (value) {
    "driver" -> SeatZone.DRIVER
    "passenger" -> SeatZone.PASSENGER
    else -> error("Unsupported persisted seat zone")
}

private fun CommandStatus.toStoredValue() = when (this) {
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
