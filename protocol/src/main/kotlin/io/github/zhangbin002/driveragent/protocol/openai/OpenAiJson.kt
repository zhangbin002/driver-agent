package io.github.zhangbin002.driveragent.protocol.openai

import com.google.gson.GsonBuilder
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParseException
import com.google.gson.JsonPrimitive
import com.google.gson.Strictness

class OpenAiProtocolException internal constructor() : RuntimeException("Invalid OpenAI protocol data.")

enum class OpenAiErrorKind { CONTEXT_LIMIT, AUTHENTICATION, OUTPUT_LIMIT, CONTENT_FILTERED, API }

private val json = GsonBuilder().setStrictness(Strictness.STRICT).create()

internal fun parseObject(text: String): JsonObject = try {
    json.fromJson(text, JsonElement::class.java)?.requireObject() ?: throw OpenAiProtocolException()
} catch (_: JsonParseException) {
    throw OpenAiProtocolException()
}

internal fun JsonElement.requireObject(): JsonObject = this as? JsonObject ?: throw OpenAiProtocolException()

internal fun JsonObject.optionalObject(key: String): JsonObject? = present(key)?.requireObject()

internal fun JsonObject.optionalArray(key: String): JsonArray? = present(key)?.let {
    it as? JsonArray ?: throw OpenAiProtocolException()
}

internal fun JsonObject.optionalString(key: String): String? = present(key)?.let {
    if (it is JsonPrimitive && it.isString) it.asString else throw OpenAiProtocolException()
}

internal fun JsonObject.requiredIndex(key: String): Int {
    val number = (get(key) as? JsonPrimitive)?.takeIf { it.isNumber }
    return number?.asString?.toIntOrNull()?.takeIf { it >= 0 } ?: throw OpenAiProtocolException()
}

internal fun classifyError(error: JsonObject): OpenAiErrorKind {
    val code = error.errorText("code")
    val type = error.errorText("type")
    val message = error.errorText("message")
    return when {
        code in contextErrorCodes || type in contextErrorCodes -> OpenAiErrorKind.CONTEXT_LIMIT
        code in authenticationErrorCodes || type in authenticationErrorCodes -> OpenAiErrorKind.AUTHENTICATION
        contextErrorPhrases.any { it in message } -> OpenAiErrorKind.CONTEXT_LIMIT
        else -> OpenAiErrorKind.API
    }
}

private fun JsonObject.present(key: String): JsonElement? = get(key)?.takeUnless { it.isJsonNull }

private fun JsonObject.errorText(key: String): String = (get(key) as? JsonPrimitive)?.asString.orEmpty().lowercase()

private val contextErrorCodes = setOf(
    "context_length_exceeded", "context_window_exceeded", "max_context_length_exceeded",
)
private val authenticationErrorCodes = setOf(
    "invalid_api_key", "authentication_error", "unauthorized", "incorrect_api_key",
)
private val contextErrorPhrases = listOf(
    "maximum context length", "context length exceeded", "context window exceeded",
)
