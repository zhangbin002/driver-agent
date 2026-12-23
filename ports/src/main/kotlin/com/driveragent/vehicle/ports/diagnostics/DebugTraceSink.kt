package com.driveragent.vehicle.ports.diagnostics

fun interface DebugTraceSink {
    fun record(category: String, action: String, details: Map<String, String>)

    companion object {
        val NONE = DebugTraceSink { _, _, _ -> }
    }
}
