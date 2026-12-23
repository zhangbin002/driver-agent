package com.driveragent.vehicle.ports.skill

import com.driveragent.vehicle.domain.skill.SkillDefinition

interface SkillCatalog {
    suspend fun load(): List<SkillDefinition>
}

fun interface ToolArgumentsReader {
    fun read(json: String): Map<String, String>
}
