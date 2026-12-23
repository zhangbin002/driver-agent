package com.driveragent.vehicle.app.bootstrap

import android.content.Context
import com.driveragent.vehicle.app.BuildConfig
import com.driveragent.vehicle.adapter.asr.AndroidAsrSource
import com.driveragent.vehicle.adapter.asr.SimulatedAsrSource
import com.driveragent.vehicle.adapter.cloud.OpenAiChatModel
import com.driveragent.vehicle.adapter.files.AssetSignalCatalog
import com.driveragent.vehicle.adapter.files.AssetSkillCatalog
import com.driveragent.vehicle.adapter.files.JsonToolArgumentsReader
import com.driveragent.vehicle.adapter.storage.DriverAgentStorage
import com.driveragent.vehicle.adapter.vehiclesim.SimVehicleAdapter
import com.driveragent.vehicle.application.chat.ChatSessionUseCase
import com.driveragent.vehicle.application.settings.ModelSettingsUseCase
import com.driveragent.vehicle.application.voice.VoiceInputUseCase
import com.driveragent.vehicle.application.workflow.WorkflowManagement
import com.driveragent.vehicle.domain.vehicle.ExecutionPolicy
import com.driveragent.vehicle.domain.vehicle.SignalCatalog
import com.driveragent.vehicle.ports.diagnostics.DebugTraceSink
import com.driveragent.vehicle.ports.workflow.WorkflowDefinitionReader
import com.driveragent.vehicle.protocol.workflow.WorkflowJson
import com.driveragent.vehicle.runtime.agent.ConversationAgent
import com.driveragent.vehicle.runtime.context.ContextWindow
import com.driveragent.vehicle.runtime.skill.SkillRuntime
import com.driveragent.vehicle.runtime.vehicle.VehicleCommandExecutor
import com.driveragent.vehicle.runtime.vehicle.VehicleSignalRuntime
import com.driveragent.vehicle.runtime.vehicle.VehicleStateStore
import com.driveragent.vehicle.runtime.workflow.WorkflowEngine
import com.driveragent.vehicle.ui.DriverAgentUiDependencies
import com.driveragent.vehicle.ui.SimPanelDependencies
import com.driveragent.vehicle.ui.WorkflowUiDependencies
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class AppGraph(context: Context, private val workflowSwitch: WorkflowSwitch) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val assets = context.assets
    private val signalSource = AssetSignalCatalog(assets)
    private val signalCatalog: SignalCatalog = runBlocking { signalSource.loadCatalog() }
    private val vehicle = SimVehicleAdapter(signalCatalog.defaults())
    private val trace = if (BuildConfig.DEBUG) AndroidDebugTraceSink else DebugTraceSink.NONE
    private val states = VehicleStateStore(vehicle, scope)
    private val stores = DriverAgentStorage.open(context)
    private val commands = VehicleCommandExecutor(
        vehicle,
        stores.commandJournal,
        scope,
        ExecutionPolicy(signalCatalog, snapshot = { states.snapshots.value }),
    )
    private val signals = VehicleSignalRuntime(signalCatalog, states, commands, trace)
    private val model = OpenAiChatModel(allowLoopbackHttp = BuildConfig.DEBUG)
    private val skills = SkillRuntime(
        AssetSkillCatalog(assets),
        JsonToolArgumentsReader,
        commands,
        signals,
        signalCatalog,
        trace,
    )
    private val agent = ConversationAgent(model, ContextWindow(), skills::prepare)
    private val chat = ChatSessionUseCase(agent, stores.chatStore, stores.modelSettingsStore)
    private val modelSettings = ModelSettingsUseCase(
        model, stores.modelSettingsStore, allowLoopbackHttp = BuildConfig.DEBUG,
    )
    private val voice = VoiceInputUseCase(AndroidAsrSource(context), scope)
    private val simulatedVoice = VoiceInputUseCase(SimulatedAsrSource("把副驾座椅加热调到二档"), scope)
    private val engine = WorkflowEngine(stores.workflowStore, states.changes, states.snapshots, commands)
    private val workflows = WorkflowManagement(
        stores.workflowStore,
        engine,
        WorkflowDefinitionReader(WorkflowJson::decodeDefinition),
    )
    private val workflowDefaults = WorkflowDefaults(assets, stores.workflowStore)

    private val workflowLifecycle = Mutex()

    suspend fun runWorkflows(): Unit = workflowLifecycle.withLock {
        prepareDemo()
        engine.start(scope)
        try {
            awaitCancellation()
        } finally {
            withContext(NonCancellable) { engine.stop() }
        }
    }

    suspend fun prepareDemo() = withContext(Dispatchers.IO) { workflowDefaults.load() }

    fun uiDependencies() = DriverAgentUiDependencies(
        chat,
        modelSettings,
        voice,
        simulatedVoice,
        WorkflowUiDependencies(workflows, workflows::importDefinition),
        SimPanelDependencies(
            states.snapshots,
            vehicle,
            workflowSwitch.enabled,
            workflowSwitch::setEnabled,
            signalCatalog,
        ),
    )

    fun stopVoice() {
        voice.cancel()
        simulatedVoice.cancel()
    }
}
