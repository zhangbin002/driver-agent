package com.driveragent.vehicle.ports.storage

import com.driveragent.vehicle.domain.vehicle.CommandKey
import com.driveragent.vehicle.domain.vehicle.CommandRecord

interface CommandJournal {
    suspend fun find(key: CommandKey): CommandRecord?
    suspend fun save(record: CommandRecord)
    suspend fun unfinished(): List<CommandRecord>
}
