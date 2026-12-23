package com.driveragent.vehicle.runtime.skill

import com.driveragent.vehicle.domain.vehicle.SignalCatalog
import com.driveragent.vehicle.domain.vehicle.SignalDescriptor
import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalReadResult
import com.driveragent.vehicle.domain.vehicle.SignalValue
import com.driveragent.vehicle.ports.vehicle.VehicleSignalAccess
import kotlin.math.abs

internal object SignalReports {
    fun format(result: SignalReadResult, catalog: SignalCatalog): String {
        val entries = result.readings.entries.joinToString(",") { (key, value) ->
            entry(key, value, catalog.find(key))
        }
        val unknown = result.unknown.joinToString(",") { "\"${escape(it.wireName)}\"" }
        return """{"signals":[$entries],"unknown":[$unknown]}"""
    }

    private fun entry(key: SignalKey, value: SignalValue, descriptor: SignalDescriptor?): String {
        val name = escape(descriptor?.displayName ?: key.wireName)
        val unit = descriptor?.unit.orEmpty()
        val unitField = if (unit.isEmpty()) "" else """"unit":"${escape(unit)}","""
        return """{"key":"${escape(key.wireName)}",$unitField"name":"$name","value":${formatValue(value)}}"""
    }

    private fun formatValue(value: SignalValue): String = when (value) {
        is SignalValue.Flag -> value.value.toString()
        is SignalValue.Number -> formatNumber(value.value)
    }

    private fun formatNumber(value: Double): String =
        if (value % 1.0 == 0.0 && abs(value) < MAX_WHOLE_NUMBER) value.toLong().toString() else value.toString()

    private fun escape(text: String): String = text.replace("\\", "\\\\").replace("\"", "\\\"")

    private const val MAX_WHOLE_NUMBER = 1e15
}
