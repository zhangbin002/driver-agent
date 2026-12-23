package io.github.zhangbin002.driveragent.app.bootstrap

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import io.github.zhangbin002.driveragent.app.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class WorkflowService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var runner: Job? = null
    private val app get() = application as DriverAgentApplication

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForeground(NOTIFICATION_ID, notification())
        if (!app.workflowSwitch.enabled.value) {
            stopSelf(startId)
            return START_NOT_STICKY
        }
        if (runner?.isActive != true) {
            runner = scope.launch { app.graph.runWorkflows() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(CHANNEL_ID, "车辆工作流", NotificationManager.IMPORTANCE_LOW)
        manager.createNotificationChannel(channel)
        val settings = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("车辆工作流运行中")
            .setContentText("正在监听模拟车况")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentIntent(settings)
            .setOngoing(true)
            .build()
    }

    private companion object {
        const val CHANNEL_ID = "vehicle-workflows"
        const val NOTIFICATION_ID = 4101
    }
}
