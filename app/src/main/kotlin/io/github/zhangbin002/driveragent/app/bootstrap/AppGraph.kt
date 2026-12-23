package io.github.zhangbin002.driveragent.app.bootstrap

import android.content.Context
import io.github.zhangbin002.driveragent.app.BuildConfig
import io.github.zhangbin002.driveragent.adapter.asr.AndroidAsrSource
import io.github.zhangbin002.driveragent.adapter.asr.SimulatedAsrSource
import io.github.zhangbin002.driveragent.adapter.cloud.OpenAiChatModel
import io.github.zhangbin002.driveragent.adapter.files.AssetSkillCatalog
import io.github.zhangbin002.driveragent.adapter.files.JsonToolArgumentsReader
import io.github.zhangbin002.driveragent.adapter.storage.DriverAgentStorage
import io.github.zhangbin002.driveragent.adapter.vehiclesim.SimVehicleAdapter
import io.github.zhangbin002.driveragent.application.chat.ChatSessionUseCase
import io.github.zhangbin002.driveragent.application.settings.ModelSettingsUseCase
import io.github.zhangbin002.driveragent.application.voice.VoiceInputUseCase
import io.github.zhangbin002.driveragent.application.workflow.WorkflowManagement
import io.github.zhangbin002.driveragent.ports.workflow.WorkflowDefinitionReader
import io.github.zhangbin002.driveragent.protocol.workflow.WorkflowJson
import io.github.zhangbin002.driveragent.runtime.agent.ConversationAgent
import io.github.zhangbin002.driveragent.runtime.context.ContextWindow
import io.github.zhangbin002.driveragent.runtime.skill.SkillRuntime
import io.github.zhangbin002.driveragent.runtime.vehicle.VehicleCommandExecutor
import io.github.zhangbin002.driveragent.runtime.vehicle.VehicleStateStore
import io.github.zhangbin002.driveragent.runtime.workflow.WorkflowEngine
import io.github.zhangbin002.driveragent.ui.DriverAgentUiDependencies
import io.github.zhangbin002.driveragent.ui.SimPanelDependencies
import io.github.zhangbin002.driveragent.ui.WorkflowUiDependencies
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

internal class AppGraph(context: Context, private val workflowSwitch: WorkflowSwitch) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val vehicle = SimVehicleAdapter()
    private val states = VehicleStateStore(vehicle, scope)
    private val stores = DriverAgentStorage.open(context)
    private val commands = VehicleCommandExecutor(vehicle, stores.commandJournal, scope)
    private val assets = context.assets
    private val model = OpenAiChatModel(allowLoopbackHttp = BuildConfig.DEBUG)
    private val skills = SkillRuntime(AssetSkillCatalog(assets), JsonToolArgumentsReader, commands)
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
        SimPanelDependencies(states.snapshots, vehicle, workflowSwitch.enabled, workflowSwitch::setEnabled),
    )

    fun stopVoice() {
        voice.cancel()
        simulatedVoice.cancel()
    }
}
