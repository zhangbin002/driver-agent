package com.driveragent.vehicle.application.settings

import com.driveragent.vehicle.domain.chat.ChatMessage
import com.driveragent.vehicle.domain.chat.ModelProfile
import com.driveragent.vehicle.domain.chat.ToolDefinition
import com.driveragent.vehicle.ports.entry.ModelConnectionStatus
import com.driveragent.vehicle.ports.model.ChatModel
import com.driveragent.vehicle.ports.model.ModelEvent
import com.driveragent.vehicle.ports.storage.ModelSettingsStore
import com.driveragent.vehicle.ports.storage.SavedModelSettings
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelSettingsUseCaseTest {
    @Test
    fun savedKeyStaysWithItsEndpointAndTestLeavesStoredSettingsIntact() = runBlocking {
        val store = MemorySettingsStore()
        val model = TestModel()
        val settings = ModelSettingsUseCase(model, store)
        val savedProfile = ModelProfile(baseUrl = "https://example.com/v1", model = "test", contextWindow = 4096)
        settings.save(savedProfile, "stored-key")
        val editedProfile = savedProfile.copy(model = "edited")
        settings.testConnection(editedProfile, "")
        assertEquals(ModelConnectionStatus.PASSED, settings.state.value.connection)
        assertEquals(listOf("stored-key"), model.keys)
        assertEquals(savedProfile, store.load()?.profile)
        assertEquals(savedProfile, settings.state.value.profile)
        settings.testConnection(editedProfile.copy(baseUrl = "https://different.example/v1"), "")
        assertEquals(ModelConnectionStatus.FAILED, settings.state.value.connection)
        assertEquals(listOf("stored-key"), model.keys)
        assertFalse(settings.state.value.busy)
        assertTrue(settings.state.value.hasApiKey)
    }

    private class MemorySettingsStore : ModelSettingsStore {
        private var saved: SavedModelSettings? = null

        override suspend fun load() = saved

        override suspend fun save(settings: SavedModelSettings) {
            saved = settings
        }
    }

    private class TestModel : ChatModel {
        val keys = mutableListOf<String>()

        override fun stream(
            profile: ModelProfile,
            apiKey: String,
            messages: List<ChatMessage>,
            tools: List<ToolDefinition>,
            maxOutputTokens: Int?,
        ) = flow {
            keys.add(apiKey)
            emit(ModelEvent.Completed)
        }
    }
}
