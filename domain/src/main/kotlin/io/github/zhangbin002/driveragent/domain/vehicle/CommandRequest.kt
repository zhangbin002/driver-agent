package io.github.zhangbin002.driveragent.domain.vehicle

enum class CommandOrigin { CHAT, WORKFLOW }

data class CommandKey(val origin: CommandOrigin, val runId: String, val stepId: String)

data class CommandRequest(val key: CommandKey, val command: VehicleCommand)

data class CommandRecord(val request: CommandRequest, val receipt: CommandReceipt)
