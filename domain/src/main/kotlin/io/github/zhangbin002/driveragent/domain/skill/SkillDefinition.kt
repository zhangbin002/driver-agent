package io.github.zhangbin002.driveragent.domain.skill

data class SkillDefinition(
    val name: String,
    val description: String,
    val instructions: String,
    val toolNames: List<String>,
)
