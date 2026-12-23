package com.driveragent.vehicle.adapter.storage

import com.driveragent.vehicle.domain.vehicle.AuditRecord
import com.driveragent.vehicle.domain.vehicle.CommandKey
import com.driveragent.vehicle.domain.vehicle.CommandOrigin
import com.driveragent.vehicle.domain.vehicle.CommandReceipt
import com.driveragent.vehicle.domain.vehicle.CommandRecord
import com.driveragent.vehicle.domain.vehicle.CommandRequest
import com.driveragent.vehicle.domain.vehicle.CommandRiskLevel
import com.driveragent.vehicle.domain.vehicle.CommandStatus
import com.driveragent.vehicle.domain.vehicle.SeatZone
import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalValue
import com.driveragent.vehicle.domain.vehicle.VehicleCommand
import org.junit.Assert.assertEquals
import org.junit.Test

class CommandRowTest {
    @Test
    fun roundTripsEachStatusOriginAndCommandVariant() {
        val commands = listOf(
            VehicleCommand.CabinTemperature(22),
            VehicleCommand.SeatHeating(SeatZone.DRIVER, 3),
            VehicleCommand.SeatHeating(SeatZone.PASSENGER, 0),
        )
        for (command in commands) {
            for (origin in CommandOrigin.entries) {
                for (status in CommandStatus.entries) {
                    val record = record(origin, status, command)
                    assertEquals(record, record.toRow().toRecord())
                }
            }
        }
    }

    @Test
    fun mapsJournalValuesToStableStorageTokens() {
        val record = record(CommandOrigin.WORKFLOW, CommandStatus.SENT, VehicleCommand.SeatHeating(SeatZone.DRIVER, 1))
        val row = record.toRow()
        assertEquals(CommandKeyColumns("workflow", "run-1", "step-2"), row.key)
        assertEquals(CommandColumns("seat_heating", "driver", 1), row.command)
        assertEquals(ReceiptColumns("receipt-3", "sent", "已发送"), row.receipt)
    }

    @Test
    fun roundTripsSetSignalCommandWithAuditRecord() {
        val command = VehicleCommand.SetSignal(SignalKey("door_pos_front_left"), SignalValue.Flag(true))
        val record = CommandRecord(
            CommandRequest(CommandKey(CommandOrigin.CHAT, "run-1", "step-2"), command),
            CommandReceipt("receipt-3", CommandStatus.FAILED, "已拒绝"),
            AuditRecord(
                CommandRiskLevel.HIGH,
                "DOOR_SPEED_LOCKOUT",
                "当前车速 42 km/h，行驶中禁止车门或后备箱操作",
                true,
                mapOf(SignalKey("vehicle_speed") to SignalValue.Number(42.0)),
                5L,
            ),
        )
        assertEquals(record, record.toRow().toRecord())
        assertEquals(
            CommandColumns("set_signal", null, 0, SignalValueColumns("door_pos_front_left", "flag", null, true)),
            record.toRow().command,
        )
    }

    @Test
    fun roundTripsNumberSetSignalAndAllowsMissingAudit() {
        val command = VehicleCommand.SetSignal(SignalKey("hvac_fan_speed"), SignalValue.Number(3.5))
        val record = CommandRecord(
            CommandRequest(CommandKey(CommandOrigin.WORKFLOW, "run-1", "step-2"), command),
            CommandReceipt("receipt-3", CommandStatus.SUCCEEDED),
        )
        assertEquals(record, record.toRow().toRecord())
        assertEquals(
            CommandColumns("set_signal", null, 0, SignalValueColumns("hvac_fan_speed", "number", 3.5, null)),
            record.toRow().command,
        )
    }

    private fun record(origin: CommandOrigin, status: CommandStatus, command: VehicleCommand): CommandRecord {
        val request = CommandRequest(CommandKey(origin, "run-1", "step-2"), command)
        return CommandRecord(request, CommandReceipt("receipt-3", status, "已发送"))
    }
}
