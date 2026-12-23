package io.github.zhangbin002.driveragent.application.settings

import io.github.zhangbin002.driveragent.domain.chat.ChatMessage
import io.github.zhangbin002.driveragent.domain.chat.ChatRole
import io.github.zhangbin002.driveragent.domain.chat.ModelProfile
import io.github.zhangbin002.driveragent.ports.entry.ModelConnectionStatus
import io.github.zhangbin002.driveragent.ports.entry.ModelSettings
import io.github.zhangbin002.driveragent.ports.entry.ModelSettingsState
import io.github.zhangbin002.driveragent.ports.model.ChatModel
import io.github.zhangbin002.driveragent.ports.model.ModelErrorKind
import io.github.zhangbin002.driveragent.ports.model.ModelEvent
import io.github.zhangbin002.driveragent.ports.model.ModelException
import io.github.zhangbin002.driveragent.ports.storage.ModelSettingsStore
import io.github.zhangbin002.driveragent.ports.storage.SavedModelSettings
import java.net.URI
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class ModelSettingsUseCase(
    private val model: ChatModel,
    private val store: ModelSettingsStore,
    private val allowLoopbackHttp: Boolean = false,
) : ModelSettings {
    private val mutableState = MutableStateFlow(ModelSettingsState())
    private val operation = Mutex()
    override val state = mutableState.asStateFlow()

    override suspend fun load() = perform("Model settings could not be loaded.") {
        val saved = store.load()
        if (saved != null) publish(saved)
    }

    override suspend fun save(profile: ModelProfile, apiKey: String) = perform("Model settings could not be saved.") {
        val settings = validatedSettings(profile, apiKey)
        store.save(settings)
        publish(settings)
    }

    override suspend fun testConnection(profile: ModelProfile, apiKey: String) = perform(
        failureMessage = "The connection test failed.",
        failedConnection = ModelConnectionStatus.FAILED,
    ) {
        val settings = validatedSettings(profile, apiKey)
        checkConnection(settings)
        mutableState.value = mutableState.value.copy(connection = ModelConnectionStatus.PASSED)
    }

    @Suppress("TooGenericExceptionCaught") // The use case also reports failures from storage implementations.
    private suspend fun perform(
        failureMessage: String,
        failedConnection: ModelConnectionStatus = ModelConnectionStatus.IDLE,
        block: suspend () -> Unit,
    ) = operation.withLock {
        mutableState.value = mutableState.value.copy(busy = true, connection = ModelConnectionStatus.IDLE, error = null)
        try {
            block()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            mutableState.value = mutableState.value.copy(
                connection = failedConnection,
                error = when (failure) {
                    is InvalidSettings, is ModelException -> failure.message
                    else -> failureMessage
                },
            )
        } finally {
            mutableState.value = mutableState.value.copy(busy = false)
        }
    }

    private suspend fun validatedSettings(profile: ModelProfile, apiKey: String): SavedModelSettings {
        val normalized = profile.copy(baseUrl = profile.baseUrl.trim(), model = profile.model.trim())
        val endpoint = endpoint(normalized)
        validateProfile(normalized)
        val key = apiKey.trim().ifEmpty { savedKeyFor(endpoint) }
        if (key.isBlank()) throw InvalidSettings("Enter the API key for this endpoint.")
        return SavedModelSettings(normalized, key)
    }

    private fun validateProfile(profile: ModelProfile) {
        if (profile.model.isBlank()) throw InvalidSettings("Enter the model name.")
        if (profile.contextWindow <= 0) throw InvalidSettings("Enter a positive context window in tokens.")
    }

    private fun endpoint(profile: ModelProfile): URI = try {
        profile.completionEndpoint(allowLoopbackHttp)
    } catch (failure: IllegalArgumentException) {
        throw InvalidSettings(failure.message ?: "Enter a valid API base URL.", failure)
    }

    private suspend fun savedKeyFor(endpoint: URI): String {
        val saved = store.load() ?: return ""
        val savedEndpoint = endpoint(saved.profile)
        return if (savedEndpoint == endpoint) saved.apiKey else ""
    }

    private suspend fun checkConnection(settings: SavedModelSettings) {
        var finished = false
        val output = (settings.profile.contextWindow / OUTPUT_SHARE).coerceIn(1, CONNECTION_TEST_OUTPUT)
        model.stream(settings.profile, settings.apiKey, connectionTestMessages, maxOutputTokens = output)
            .collect { if (it == ModelEvent.Completed) finished = true }
        if (!finished) throw ModelException(ModelErrorKind.PROTOCOL)
    }

    private fun publish(settings: SavedModelSettings) {
        mutableState.value = mutableState.value.copy(
            profile = settings.profile,
            hasApiKey = settings.apiKey.isNotBlank(),
        )
    }

    private class InvalidSettings(message: String, cause: Throwable? = null) : IllegalArgumentException(message, cause)

    private companion object {
        const val CONNECTION_TEST_OUTPUT = 8
        const val OUTPUT_SHARE = 4
        val connectionTestMessages = listOf(ChatMessage(ChatRole.USER, "Reply with OK."))
    }
}
