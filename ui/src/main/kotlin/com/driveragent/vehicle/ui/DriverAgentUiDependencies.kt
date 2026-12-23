package com.driveragent.vehicle.ui

import com.driveragent.vehicle.domain.vehicle.SignalCatalog
import com.driveragent.vehicle.domain.vehicle.VehicleSnapshot
import com.driveragent.vehicle.ports.entry.ChatSession
import com.driveragent.vehicle.ports.entry.ModelSettings
import com.driveragent.vehicle.ports.vehicle.SimulatedVehicleInput
import com.driveragent.vehicle.ports.voice.VoiceInput
import com.driveragent.vehicle.ports.workflow.WorkflowEntry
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
    val catalog: SignalCatalog,
)
