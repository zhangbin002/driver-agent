package io.github.zhangbin002.driveragent.adapter.storage

import io.github.zhangbin002.driveragent.domain.vehicle.CommandKey
import io.github.zhangbin002.driveragent.domain.vehicle.CommandOrigin
import io.github.zhangbin002.driveragent.domain.vehicle.CommandReceipt
import io.github.zhangbin002.driveragent.domain.vehicle.CommandRecord
import io.github.zhangbin002.driveragent.domain.vehicle.CommandRequest
import io.github.zhangbin002.driveragent.domain.vehicle.CommandStatus
import io.github.zhangbin002.driveragent.domain.vehicle.SeatZone
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleCommand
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

    private fun record(origin: CommandOrigin, status: CommandStatus, command: VehicleCommand): CommandRecord {
        val request = CommandRequest(CommandKey(origin, "run-1", "step-2"), command)
        return CommandRecord(request, CommandReceipt("receipt-3", status, "已发送"))
    }
}
