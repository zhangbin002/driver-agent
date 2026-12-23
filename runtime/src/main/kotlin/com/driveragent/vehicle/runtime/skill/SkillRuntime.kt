package com.driveragent.vehicle.runtime.skill

import com.driveragent.vehicle.domain.chat.ToolCall
import com.driveragent.vehicle.domain.vehicle.CommandKey
import com.driveragent.vehicle.domain.vehicle.CommandOrigin
import com.driveragent.vehicle.domain.vehicle.CommandRequest
import com.driveragent.vehicle.domain.vehicle.SignalCatalog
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
        return when (tool) {
            is VehicleTool.Query -> tool.run(values)
            is VehicleTool.Write -> submit(tool, values, turnId, call)
        }
    }

    private suspend fun submit(
        tool: VehicleTool.Write,
        values: Map<String, String>,
        turnId: String,
        call: ToolCall,
    ): String {
        val command = tool.build(values) ?: return "FAILED: Invalid tool arguments"
        val key = CommandKey(CommandOrigin.CHAT, turnId, call.id)
        val receipt = executor.submit(CommandRequest(key, command))
        return "${receipt.status}: ${receipt.detail}".trimEnd()
    }
}
