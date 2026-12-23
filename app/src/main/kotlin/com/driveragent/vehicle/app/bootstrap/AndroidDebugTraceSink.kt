package com.driveragent.vehicle.app.bootstrap

import android.util.Log
import com.driveragent.vehicle.ports.diagnostics.DebugTraceSink

internal object AndroidDebugTraceSink : DebugTraceSink {
    override fun record(category: String, action: String, details: Map<String, String>) {
        val safe = details.entries.joinToString(" ") { (key, value) ->
            "$key=${value.replace("\n", " ").take(MAX_DETAIL_LENGTH)}"
        }
        Log.d("DriverAgentTrace", "category=$category action=$action $safe")
    }

    private const val MAX_DETAIL_LENGTH = 160
}
