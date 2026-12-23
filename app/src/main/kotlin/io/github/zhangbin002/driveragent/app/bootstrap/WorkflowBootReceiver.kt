package io.github.zhangbin002.driveragent.app.bootstrap

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class WorkflowBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            val app = context.applicationContext as DriverAgentApplication
            app.workflowSwitch.resumeIfEnabled()
        }
    }
}
