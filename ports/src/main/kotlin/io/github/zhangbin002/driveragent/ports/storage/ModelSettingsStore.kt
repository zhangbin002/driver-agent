package io.github.zhangbin002.driveragent.ports.storage

import io.github.zhangbin002.driveragent.domain.chat.ModelProfile

interface ModelSettingsStore {
    suspend fun load(): SavedModelSettings?

    /** Save the profile and credential as a single configuration. Protect the credential at rest. */
    suspend fun save(settings: SavedModelSettings)
}

class SavedModelSettings(val profile: ModelProfile, val apiKey: String)
