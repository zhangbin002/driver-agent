package com.driveragent.vehicle.domain.vehicle

enum class CommandOrigin { CHAT, WORKFLOW }

data class CommandKey(val origin: CommandOrigin, val runId: String, val stepId: String)

data class CommandRequest(val key: CommandKey, val command: VehicleCommand)

data class CommandRecord(
    val request: CommandRequest,
    val receipt: CommandReceipt,
    val audit: AuditRecord? = null,
)
