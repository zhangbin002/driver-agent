package io.github.zhangbin002.driveragent.protocol.skill

import io.github.zhangbin002.driveragent.domain.skill.SkillDefinition
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

object SkillCodec {
    fun decode(markdown: String, manifest: String): SkillDefinition {
        val lines = markdown.lineSequence().toList()
        require(lines.firstOrNull() == "---") { "Skill front matter required" }
        val end = lines.drop(1).indexOf("---") + 1
        require(end > 1) { "Missing skill front matter" }
        val metadata = lines.subList(1, end).associate(::metadataEntry)
        val instructions = lines.drop(end + 1).joinToString("\n").trim()
        require(instructions.isNotEmpty()) { "Missing skill instructions" }
        return SkillDefinition(
            requireNotNull(metadata["name"]) { "Skill name required" },
            requireNotNull(metadata["description"]) { "Skill description required" },
            instructions,
            toolNames(manifest),
        )
    }

    fun readArguments(json: String): Map<String, String> {
        val arguments = Json.parseToJsonElement(json) as? JsonObject
        requireNotNull(arguments) { "Tool arguments must be an object" }
        return arguments.mapValues { (_, value) ->
            require(value is JsonPrimitive) { "Tool arguments must be scalar" }
            value.content
        }
    }

    private fun metadataEntry(line: String): Pair<String, String> {
        val key = line.substringBefore(':').trim()
        val value = line.substringAfter(':', "").trim()
        require(key.isNotEmpty() && value.isNotEmpty()) { "Invalid skill metadata" }
        return key to value
    }

    private fun toolNames(manifest: String): List<String> {
        val body = Json.parseToJsonElement(manifest) as? JsonObject
        val values = requireNotNull(body?.get("tools") as? JsonArray) { "Skill manifest tools required" }
        return values.map { value ->
            require(value is JsonPrimitive && value.isString) { "Invalid skill tool name" }
            value.content
        }.distinct()
    }
}
