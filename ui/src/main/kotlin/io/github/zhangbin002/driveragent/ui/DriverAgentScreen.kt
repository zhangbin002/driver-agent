package io.github.zhangbin002.driveragent.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun DriverAgentScreen() {
    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            Text("车辆 AI Agent", Modifier.padding(16.dp))
        }
    }
}

@Composable
fun DriverAgentScreen(dependencies: DriverAgentUiDependencies) {
    val scope = rememberCoroutineScope()
    var page by rememberSaveable { mutableStateOf(AgentPage.CHAT) }
    val pageState = rememberSaveableStateHolder()
    LaunchedEffect(dependencies.chatSession) { dependencies.chatSession.load() }
    LaunchedEffect(dependencies.modelSettings) { dependencies.modelSettings.load() }

    MaterialTheme {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.safeDrawingPadding()) {
                Text("车辆 AI Agent", Modifier.padding(16.dp), style = MaterialTheme.typography.titleLarge)
                AgentTabs(page) { page = it }
                pageState.SaveableStateProvider(page) {
                    when (page) {
                        AgentPage.CHAT -> ChatScreen(dependencies, scope)
                        AgentPage.MODEL -> ModelSettingsScreen(dependencies.modelSettings, scope)
                        AgentPage.WORKFLOWS -> WorkflowScreen(dependencies.workflows, scope)
                        AgentPage.SIMULATION -> SimPanel(dependencies.simulation, scope)
                    }
                }
            }
        }
    }
}

@Composable
private fun AgentTabs(page: AgentPage, onSelect: (AgentPage) -> Unit) {
    ScrollableTabRow(selectedTabIndex = page.ordinal, modifier = Modifier.fillMaxWidth(), edgePadding = 0.dp) {
        AgentPage.entries.forEach { candidate ->
            Tab(selected = page == candidate, onClick = { onSelect(candidate) }, text = { Text(candidate.title) })
        }
    }
}

private enum class AgentPage(val title: String) {
    CHAT("对话"),
    MODEL("模型设置"),
    WORKFLOWS("工作流"),
    SIMULATION("模拟车况"),
}
