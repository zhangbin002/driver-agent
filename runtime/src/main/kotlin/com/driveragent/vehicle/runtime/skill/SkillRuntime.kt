package com.driveragent.vehicle.runtime.skill

import com.driveragent.vehicle.domain.chat.ToolCall
import com.driveragent.vehicle.domain.vehicle.CommandKey
import com.driveragent.vehicle.domain.vehicle.CommandOrigin
import com.driveragent.vehicle.domain.vehicle.CommandRequest
import com.driveragent.vehicle.domain.vehicle.SignalCatalog
import com.driveragent.vehicle.ports.diagnostics.DebugTraceSink
import com.driveragent.vehicle.ports.skill.SkillCatalog
import com.driveragent.vehicle.ports.skill.ToolArgumentsReader
import com.driveragent.vehicle.ports.vehicle.VehicleSignalAccess
import com.driveragent.vehicle.runtime.agent.TurnSkills
import com.driveragent.vehicle.runtime.vehicle.VehicleCommandExecutor

class SkillRuntime(
    private val catalog: SkillCatalog,
    private val arguments: ToolArgumentsReader,
    private val executor: VehicleCommandExecutor,
    private val signals: VehicleSignalAccess,
    private val signalCatalog: SignalCatalog,
    private val trace: DebugTraceSink = DebugTraceSink.NONE,
) {
    suspend fun prepare(): TurnSkills {
        val skills = catalog.load()
        val names = skills.flatMap { it.toolNames }.toSet()
        val tools = VehicleTools(signalCatalog, signals).all().filterKeys { it in names }
        return TurnSkills(skills.map { it.instructions }, tools.values.map { it.definition }) { turnId, call ->
            invoke(turnId, call, tools)
        }
    }

    private suspend fun invoke(turnId: String, call: ToolCall, tools: Map<String, VehicleTool>): String {
        val tool = tools[call.name] ?: return "FAILED: Tool is unavailable"
        val values = try {
            arguments.read(call.argumentsJson)
        } catch (_: IllegalArgumentException) {
            return "FAILED: Invalid tool arguments"
        }
        trace.record("tool", "start", mapOf("name" to call.name, "callId" to call.id))
        val result = when (tool) {
            is VehicleTool.Query -> tool.run(values)
            is VehicleTool.Write -> submit(tool, values, turnId, call)
        }
        trace.record(
            "tool",
            "finish",
            mapOf(
                "name" to call.name,
                "callId" to call.id,
                "result" to result.take(TRACE_VALUE_LIMIT),
            ),
        )
        return result
    }

    private suspend fun submit(
        tool: VehicleTool.Write,
        values: Map<String, String>,
        turnId: String,
        call: ToolCall,
    ): String {
        val command = tool.build(values) ?: return "FAILED: Invalid tool arguments"
        val key = CommandKey(CommandOrigin.CHAT, turnId, call.id)
        trace.record(
            "command",
            "submit",
            mapOf(
                "callId" to call.id,
                "key" to key.toString(),
                "command" to command.toString().take(TRACE_VALUE_LIMIT),
            ),
        )
        val receipt = executor.submit(CommandRequest(key, command))
        return "${receipt.status}: ${receipt.detail}".trimEnd()
    }

    private companion object {
        const val TRACE_VALUE_LIMIT = 160
    }
}
