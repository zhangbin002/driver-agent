package io.github.zhangbin002.driveragent.ui

import io.github.zhangbin002.driveragent.domain.vehicle.VehicleSnapshot
import io.github.zhangbin002.driveragent.ports.entry.ChatSession
import io.github.zhangbin002.driveragent.ports.entry.ModelSettings
import io.github.zhangbin002.driveragent.ports.vehicle.SimulatedVehicleInput
import io.github.zhangbin002.driveragent.ports.voice.VoiceInput
import io.github.zhangbin002.driveragent.ports.workflow.WorkflowEntry
import kotlinx.coroutines.flow.StateFlow

data class DriverAgentUiDependencies(
    val chatSession: ChatSession,
    val modelSettings: ModelSettings,
    val systemVoiceInput: VoiceInput,
    val simulatedVoiceInput: VoiceInput,
    val workflows: WorkflowUiDependencies,
    val simulation: SimPanelDependencies,
)

/** [importWorkflow] accepts JSON text and returns null on success or a displayable error. */
data class WorkflowUiDependencies(
    val entry: WorkflowEntry,
    val importWorkflow: suspend (String) -> String? = entry::importDefinition,
)

data class SimPanelDependencies(
    val vehicleState: StateFlow<VehicleSnapshot?>,
    val input: SimulatedVehicleInput,
    val workflowsEnabled: StateFlow<Boolean>,
    val onWorkflowsEnabledChange: suspend (Boolean) -> Unit,
)
