package io.github.zhangbin002.driveragent.ports.storage

import io.github.zhangbin002.driveragent.domain.vehicle.CommandKey
import io.github.zhangbin002.driveragent.domain.vehicle.CommandRecord

interface CommandJournal {
    suspend fun find(key: CommandKey): CommandRecord?
    suspend fun save(record: CommandRecord)
    suspend fun unfinished(): List<CommandRecord>
}
