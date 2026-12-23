package io.github.zhangbin002.driveragent.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import io.github.zhangbin002.driveragent.app.bootstrap.DriverAgentApplication
import io.github.zhangbin002.driveragent.ui.DriverAgentScreen

class MainActivity : ComponentActivity() {
    private val graph get() = (application as DriverAgentApplication).graph

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dependencies = graph.uiDependencies()
        setContent {
            LaunchedEffect(Unit) { graph.prepareDemo() }
            DriverAgentScreen(dependencies)
        }
    }

    override fun onStop() {
        graph.stopVoice()
        super.onStop()
    }
}
