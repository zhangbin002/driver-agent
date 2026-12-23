package io.github.zhangbin002.driveragent.app.bootstrap

import android.app.Application

class DriverAgentApplication : Application() {
    internal val workflowSwitch by lazy { WorkflowSwitch(this) }
    internal val graph by lazy { AppGraph(this, workflowSwitch) }
}
