package io.github.zhangbin002.driveragent.domain.vehicle

data class VehicleCommand(val action: String, val arguments: Map<String, String>)

data class CommandReceipt(val commandId: String, val status: CommandStatus, val detail: String = "")

enum class CommandStatus { QUEUED, SENT, SUCCEEDED, FAILED, CANCELLED, UNKNOWN }
