package io.github.zhangbin002.driveragent.protocol.workflow

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal fun parseObject(text: String): JsonObject = Json.parseToJsonElement(text).asObject("root")

internal fun JsonElement?.asObject(field: String): JsonObject =
    this as? JsonObject ?: throw IllegalArgumentException("'$field' must be an object")

internal fun JsonObject.obj(field: String): JsonObject = get(field).asObject(field)

internal fun JsonObject.array(field: String): JsonArray =
    get(field) as? JsonArray ?: throw IllegalArgumentException("'$field' must be an array")

internal fun JsonObject.primitive(field: String): JsonPrimitive =
    get(field) as? JsonPrimitive ?: throw IllegalArgumentException("'$field' must be a primitive")

internal fun JsonObject.string(field: String): String =
    primitive(field).takeIf { it.isString }?.content ?: throw IllegalArgumentException("'$field' must be a string")

internal fun JsonObject.int(field: String): Int =
    numericText(field).toIntOrNull() ?: throw IllegalArgumentException("'$field' must be a 32-bit integer")

internal fun JsonObject.long(field: String): Long =
    numericText(field).toLongOrNull() ?: throw IllegalArgumentException("'$field' must be a 64-bit integer")

internal fun JsonObject.optional(field: String): JsonElement? = get(field)?.takeUnless { it == JsonNull }

private fun JsonObject.numericText(field: String): String =
    primitive(field).takeUnless { it.isString }?.content ?: throw IllegalArgumentException("'$field' must be a number")
