package com.driveragent.vehicle.ports.entry

import com.driveragent.vehicle.domain.chat.ModelProfile
import kotlinx.coroutines.flow.StateFlow

interface ModelSettings {
    val state: StateFlow<ModelSettingsState>
    suspend fun load()
    suspend fun save(profile: ModelProfile, apiKey: String)
    suspend fun testConnection(profile: ModelProfile, apiKey: String)
}

data class ModelSettingsState(
    val profile: ModelProfile = ModelProfile(),
    val hasApiKey: Boolean = false,
    val busy: Boolean = false,
    val connection: ModelConnectionStatus = ModelConnectionStatus.IDLE,
    val error: String? = null,
)

enum class ModelConnectionStatus { IDLE, PASSED, FAILED }
