package com.driveragent.vehicle.domain.skill

data class SkillDefinition(
    val name: String,
    val description: String,
    val instructions: String,
    val toolNames: List<String>,
)
