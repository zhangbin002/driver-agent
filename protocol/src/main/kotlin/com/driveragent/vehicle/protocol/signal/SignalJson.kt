package com.driveragent.vehicle.protocol.signal

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal fun JsonObject.primitiveOrNull(field: String): JsonPrimitive? =
    get(field)?.takeUnless { it == JsonNull } as? JsonPrimitive

internal fun JsonObject.optString(field: String): String =
    primitiveOrNull(field)?.takeIf { it.isString }?.content ?: ""

internal fun JsonObject.optBoolean(field: String): Boolean {
    val primitive = primitiveOrNull(field) ?: return false
    if (primitive.isString) return false
    return primitive.content.toBooleanStrictOrNull() ?: false
}

internal fun JsonObject.optDouble(field: String): Double? {
    val primitive = primitiveOrNull(field) ?: return null
    if (primitive.isString) return null
    return primitive.content.toDoubleOrNull()
}

internal fun JsonObject.optLong(field: String): Long? {
    val primitive = primitiveOrNull(field) ?: return null
    if (primitive.isString) return null
    return primitive.content.toLongOrNull()
}

internal fun JsonObject.optInt(field: String): Int {
    val primitive = primitiveOrNull(field) ?: return 0
    if (primitive.isString) return 0
    return primitive.content.toIntOrNull() ?: 0
}
