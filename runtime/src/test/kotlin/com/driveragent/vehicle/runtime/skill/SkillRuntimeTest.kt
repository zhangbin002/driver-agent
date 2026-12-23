package com.driveragent.vehicle.runtime.skill

import com.driveragent.vehicle.domain.chat.ToolCall
import com.driveragent.vehicle.domain.chat.ToolDefinition
import com.driveragent.vehicle.domain.vehicle.CommandKey
import com.driveragent.vehicle.domain.vehicle.CommandOrigin
import com.driveragent.vehicle.domain.vehicle.CommandReceipt
import com.driveragent.vehicle.domain.vehicle.CommandRecord
import com.driveragent.vehicle.domain.vehicle.CommandRequest
import com.driveragent.vehicle.domain.vehicle.CommandStatus
import com.driveragent.vehicle.domain.vehicle.ExecutionPolicy
import com.driveragent.vehicle.domain.vehicle.SignalCatalog
import com.driveragent.vehicle.domain.vehicle.SignalDescriptor
import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalKind
import com.driveragent.vehicle.domain.vehicle.SignalSpec
import com.driveragent.vehicle.domain.vehicle.SignalReadResult
import com.driveragent.vehicle.domain.vehicle.SignalUpdate
import com.driveragent.vehicle.domain.vehicle.SignalValue
import com.driveragent.vehicle.domain.vehicle.VehicleCommand
import com.driveragent.vehicle.domain.skill.SkillDefinition
import com.driveragent.vehicle.ports.skill.SkillCatalog
import com.driveragent.vehicle.ports.skill.ToolArgumentsReader
import com.driveragent.vehicle.ports.storage.CommandJournal
import com.driveragent.vehicle.ports.vehicle.VehicleCommandGateway
import com.driveragent.vehicle.ports.vehicle.VehicleSignalAccess
import com.driveragent.vehicle.runtime.vehicle.VehicleCommandExecutor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SkillRuntimeTest {
    @Test
    fun exposesWhitelistedToolsAndRunsQueryAndWritePaths() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val gateway = RecordingGateway()
            val executor = VehicleCommandExecutor(
                gateway,
                MemoryJournal(),
                scope,
                ExecutionPolicy(catalog()),
            )
            val runtime = SkillRuntime(
                FakeSkillCatalog(),
                FakeArguments(),
                executor,
                FakeSignalAccess(),
                catalog(),
            )

            val turn = runtime.prepare()
            assertEquals(
                listOf("read_vehicle_signals", "set_hvac_control", "set_body_control"),
                turn.tools.map(ToolDefinition::name),
            )

            val reading = turn.execute(
                "turn-1",
                ToolCall("call-1", "read_vehicle_signals", """{"keys":"vehicle_speed"}"""),
            )
            assertTrue(reading.contains(""""key":"vehicle_speed""""))
            assertTrue(reading.contains(""""name":"车速""""))
            assertTrue(reading.contains(""""value":42"""))

            val control = turn.execute(
                "turn-1",
                ToolCall("call-2", "set_hvac_control", """{"target":"fan_speed","value":"3"}"""),
            )
            assertEquals("SUCCEEDED:", control)
            assertEquals(
                listOf<VehicleCommand>(VehicleCommand.SetSignal(SignalKey("hvac_fan_speed"), SignalValue.Number(3.0))),
                gateway.sent,
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun supermateIntersectionTargetsBuildSetSignalCommands() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val gateway = RecordingGateway()
            val executor = VehicleCommandExecutor(
                gateway,
                MemoryJournal(),
                scope,
                ExecutionPolicy(catalog()),
            )
            val runtime = SkillRuntime(
                FakeSkillCatalog(),
                FakeArguments(),
                executor,
                FakeSignalAccess(),
                catalog(),
            )
            val turn = runtime.prepare()

            turn.execute("turn-2", ToolCall("c0", "set_hvac_control", HVAC_DRIVER_ARGUMENTS))
            turn.execute("turn-2", ToolCall("c1", "set_hvac_control", HVAC_REAR_ARGUMENTS))
            turn.execute("turn-2", ToolCall("c2", "set_hvac_control", HVAC_RECYCLE_ARGUMENTS))
            turn.execute("turn-2", ToolCall("c3", "set_body_control", BODY_WINDOW_ARGUMENTS))
            turn.execute("turn-2", ToolCall("c4", "set_body_control", BODY_SUNROOF_ARGUMENTS))
            turn.execute("turn-2", ToolCall("c5", "set_body_control", BODY_LOCK_ARGUMENTS))

            assertEquals(
                listOf(
                    VehicleCommand.SetSignal(SignalKey("hvac_temperature_driver"), SignalValue.Number(20.0)),
                    VehicleCommand.SetSignal(SignalKey("hvac_temperature_rear"), SignalValue.Number(24.0)),
                    VehicleCommand.SetSignal(SignalKey("hvac_recirculation"), SignalValue.Flag(true)),
                    VehicleCommand.SetSignal(SignalKey("window_pos_front_left"), SignalValue.Number(50.0)),
                    VehicleCommand.SetSignal(SignalKey("sunroof_pos"), SignalValue.Number(100.0)),
                    VehicleCommand.SetSignal(SignalKey("child_lock_rear_left"), SignalValue.Flag(true)),
                ),
                gateway.sent,
            )
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun unknownToolAndInvalidArgumentsFail() = runBlocking {
        val scope = CoroutineScope(coroutineContext + Job())
        try {
            val runtime = SkillRuntime(
                FakeSkillCatalog(),
                FakeArguments(),
                VehicleCommandExecutor(RecordingGateway(), MemoryJournal(), scope),
                FakeSignalAccess(),
                catalog(),
            )
            val turn = runtime.prepare()

            assertEquals("FAILED: Tool is unavailable", turn.execute("turn-1", ToolCall("call-1", "missing", "{}")))
            assertEquals(
                "FAILED: Invalid tool arguments",
                turn.execute("turn-1", ToolCall("call-2", "set_hvac_control", "bad")),
            )
        } finally {
            scope.cancel()
        }
    }

    private fun catalog() = SignalCatalog(
        listOf(
            SignalDescriptor(
                SPEED, "车速", "driving", SignalKind.NUMBER,
                SignalSpec(unit = "km/h", exposedToModel = true),
            ),
            SignalDescriptor(
                FAN, "空调风速", "climate", SignalKind.NUMBER,
                SignalSpec(unit = "档", min = 0.0, max = 8.0, settable = true),
            ),
            SignalDescriptor(
                SignalKey("hvac_temperature_driver"), "主驾空调温度", "climate", SignalKind.NUMBER,
                SignalSpec(unit = "°C", min = 16.0, max = 30.0, settable = true),
            ),
            SignalDescriptor(
                SignalKey("hvac_temperature_rear"), "后排空调温度", "climate", SignalKind.NUMBER,
                SignalSpec(unit = "°C", min = 16.0, max = 30.0, settable = true),
            ),
            SignalDescriptor(
                SignalKey("hvac_recirculation"), "空调内循环", "climate", SignalKind.FLAG,
                SignalSpec(settable = true),
            ),
            SignalDescriptor(
                SignalKey("window_pos_front_left"), "主驾车窗开度", "window", SignalKind.NUMBER,
                SignalSpec(unit = "%", min = 0.0, max = 100.0, settable = true),
            ),
            SignalDescriptor(
                SignalKey("sunroof_pos"), "天窗开度", "window", SignalKind.NUMBER,
                SignalSpec(unit = "%", min = 0.0, max = 100.0, settable = true),
            ),
            SignalDescriptor(
                SignalKey("child_lock_rear_left"), "后排左儿童锁", "body", SignalKind.FLAG,
                SignalSpec(settable = true),
            ),
        ),
    )

    private class FakeSkillCatalog : SkillCatalog {
        override suspend fun load() = listOf(
            SkillDefinition("signals", "读取车机信号", "读取说明", listOf("read_vehicle_signals")),
            SkillDefinition("climate", "空调控制", "空调说明", listOf("set_hvac_control")),
            SkillDefinition("body", "车身控制", "车身说明", listOf("set_body_control")),
        )
    }

    private class FakeArguments : ToolArgumentsReader {
        override fun read(json: String): Map<String, String> = when (json) {
            READ_ARGUMENTS -> mapOf("keys" to "vehicle_speed")
            HVAC_ARGUMENTS -> mapOf("target" to "fan_speed", "value" to "3")
            HVAC_DRIVER_ARGUMENTS -> mapOf("target" to "temperature", "value" to "20")
            HVAC_REAR_ARGUMENTS -> mapOf("target" to "temperature", "position" to "rear", "value" to "24")
            HVAC_RECYCLE_ARGUMENTS -> mapOf("target" to "recirculation", "value" to "on")
            BODY_WINDOW_ARGUMENTS -> mapOf("target" to "window", "position" to "front_left", "value" to "50")
            BODY_SUNROOF_ARGUMENTS -> mapOf("target" to "sunroof", "value" to "open")
            BODY_LOCK_ARGUMENTS -> mapOf("target" to "child_lock", "position" to "rear_left", "value" to "on")
            else -> throw IllegalArgumentException("Unsupported arguments")
        }
    }

    private class FakeSignalAccess : VehicleSignalAccess {
        override suspend fun read(keys: List<SignalKey>) = SignalReadResult(
            mapOf(SPEED to SignalValue.Number(42.0)),
            keys.filter { it != SPEED },
        )

        override suspend fun set(key: CommandKey, update: SignalUpdate) =
            CommandReceipt("id", CommandStatus.SUCCEEDED)
    }

    private class RecordingGateway : VehicleCommandGateway {
        val sent = mutableListOf<VehicleCommand>()
        override suspend fun execute(commandId: String, command: VehicleCommand): CommandReceipt {
            sent.add(command)
            return CommandReceipt(commandId, CommandStatus.SUCCEEDED)
        }
    }

    private class MemoryJournal : CommandJournal {
        private val entries = mutableMapOf<CommandKey, CommandRecord>()
        override suspend fun find(key: CommandKey) = entries[key]
        override suspend fun unfinished() = emptyList<CommandRecord>()
        override suspend fun save(record: CommandRecord) {
            entries[record.request.key] = record
        }
    }

    private companion object {
        val SPEED = SignalKey("vehicle_speed")
        val FAN = SignalKey("hvac_fan_speed")
        const val READ_ARGUMENTS = """{"keys":"vehicle_speed"}"""
        const val HVAC_ARGUMENTS = """{"target":"fan_speed","value":"3"}"""
        const val HVAC_DRIVER_ARGUMENTS = """{"target":"temperature","value":"20"}"""
        const val HVAC_REAR_ARGUMENTS = """{"target":"temperature","position":"rear","value":"24"}"""
        const val HVAC_RECYCLE_ARGUMENTS = """{"target":"recirculation","value":"on"}"""
        const val BODY_WINDOW_ARGUMENTS = """{"target":"window","position":"front_left","value":"50"}"""
        const val BODY_SUNROOF_ARGUMENTS = """{"target":"sunroof","value":"open"}"""
        const val BODY_LOCK_ARGUMENTS = """{"target":"child_lock","position":"rear_left","value":"on"}"""
    }
}
