package com.driveragent.vehicle.adapter.storage

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.driveragent.vehicle.domain.vehicle.CommandKey
import com.driveragent.vehicle.domain.vehicle.CommandRecord
import com.driveragent.vehicle.domain.vehicle.CommandStatus
import com.driveragent.vehicle.ports.storage.CommandJournal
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
