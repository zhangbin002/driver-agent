package io.github.zhangbin002.driveragent.domain.chat

import java.net.URI
import java.net.URISyntaxException

private const val DEFAULT_CONTEXT_WINDOW = 8192
private const val INVALID_BASE_URL = "Use an HTTPS model API base URL without credentials, query, or fragment."

/** Connection settings safe to store alongside non-secret application data. */
data class ModelProfile(
    val baseUrl: String = "https://llm-center.modelbest.co/v1",
    val model: String = "deepseek-v4.1-flash-mb",
    val contextWindow: Int = DEFAULT_CONTEXT_WINDOW,
) {
    fun completionEndpoint(allowLoopbackHttp: Boolean = false): URI {
        val base = try {
            URI(baseUrl)
        } catch (_: URISyntaxException) {
            throw IllegalArgumentException(INVALID_BASE_URL)
        }
        require(base.host != null && base.rawUserInfo == null) { INVALID_BASE_URL }
        require(base.rawQuery == null && base.rawFragment == null) { INVALID_BASE_URL }
        require(base.port == -1 || base.port in 1..MAX_PORT) { INVALID_BASE_URL }
        require(isSupportedScheme(base, allowLoopbackHttp)) { INVALID_BASE_URL }
        return URI.create(base.toASCIIString().trimEnd('/') + "/chat/completions")
    }

    private fun isSupportedScheme(base: URI, allowLoopbackHttp: Boolean): Boolean =
        base.scheme.equals("https", ignoreCase = true) ||
            (allowLoopbackHttp && base.scheme.equals("http", ignoreCase = true) && base.host in loopbackHosts)

    private companion object {
        const val MAX_PORT = 65535
        val loopbackHosts = setOf("127.0.0.1", "[::1]")
    }
}
