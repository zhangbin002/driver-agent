package io.github.zhangbin002.driveragent.runtime.skill

import io.github.zhangbin002.driveragent.domain.chat.ToolCall
import io.github.zhangbin002.driveragent.domain.vehicle.CommandKey
import io.github.zhangbin002.driveragent.domain.vehicle.CommandOrigin
import io.github.zhangbin002.driveragent.domain.vehicle.CommandRequest
import io.github.zhangbin002.driveragent.ports.skill.SkillCatalog
import io.github.zhangbin002.driveragent.ports.skill.ToolArgumentsReader
import io.github.zhangbin002.driveragent.runtime.agent.TurnSkills
import io.github.zhangbin002.driveragent.runtime.vehicle.VehicleCommandExecutor

class SkillRuntime(
    private val catalog: SkillCatalog,
    private val arguments: ToolArgumentsReader,
    private val executor: VehicleCommandExecutor,
) {
    suspend fun prepare(): TurnSkills {
        val skills = catalog.load()
        val names = skills.flatMap { it.toolNames }.toSet()
        val tools = VehicleTools.all.filterKeys { it in names }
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
        val command = tool.command(values) ?: return "FAILED: Invalid tool arguments"
        val key = CommandKey(CommandOrigin.CHAT, turnId, call.id)
        val receipt = executor.submit(CommandRequest(key, command))
        return "${receipt.status}: ${receipt.detail}".trimEnd()
    }
}
