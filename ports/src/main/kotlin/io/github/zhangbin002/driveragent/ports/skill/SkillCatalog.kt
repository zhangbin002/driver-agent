package io.github.zhangbin002.driveragent.ports.skill

import io.github.zhangbin002.driveragent.domain.skill.SkillDefinition

interface SkillCatalog {
    suspend fun load(): List<SkillDefinition>
}

fun interface ToolArgumentsReader {
    fun read(json: String): Map<String, String>
}
