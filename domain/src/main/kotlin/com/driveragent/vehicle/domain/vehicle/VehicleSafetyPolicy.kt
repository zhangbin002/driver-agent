package com.driveragent.vehicle.domain.vehicle

object VehicleSafetyPolicy {
    const val SPEED_LOCKOUT = "DOOR_SPEED_LOCKOUT"
    private const val STATIONARY_SPEED_KMH = 1.0
    private const val SPEED_FRESH_MILLIS = 2_000L
    private val speedKey = SignalKey("vehicle_speed")
    private val gearKey = SignalKey("vehicle_gear")
    private val highRiskPrefixes = listOf("door_pos_", "trunk_pos")
    private val mediumRiskPrefixes = listOf("head_light_switch", "rear_fog_lamp_switch")
    private val decisionKeys = listOf(speedKey, gearKey)

    fun riskLevel(command: VehicleCommand): CommandRiskLevel = when (command) {
        is VehicleCommand.SetSignal -> riskLevel(command.key)
        is VehicleCommand.SeatHeating, is VehicleCommand.CabinTemperature -> CommandRiskLevel.LOW
    }

    fun riskLevel(key: SignalKey): CommandRiskLevel {
        val name = key.wireName
        return when {
            highRiskPrefixes.any(name::startsWith) -> CommandRiskLevel.HIGH
            mediumRiskPrefixes.any(name::startsWith) -> CommandRiskLevel.MEDIUM
            else -> CommandRiskLevel.LOW
        }
    }

    fun audit(command: VehicleCommand, snapshot: VehicleSnapshot?, nowMillis: Long): AuditVerdict {
        if (command !is VehicleCommand.SetSignal || snapshot == null) return AuditVerdict.Allow
        if (riskLevel(command.key) != CommandRiskLevel.HIGH) return AuditVerdict.Allow
        val speed = snapshot.freshValue(speedKey, nowMillis, SPEED_FRESH_MILLIS) as? SignalValue.Number
            ?: return AuditVerdict.Deny(SPEED_LOCKOUT, "车速状态未知，暂不允许车门或后备箱操作")
        val current = speed.value
        if (current >= STATIONARY_SPEED_KMH) {
            return AuditVerdict.Deny(SPEED_LOCKOUT, "当前车速 ${trim(current)} km/h，行驶中禁止车门或后备箱操作")
        }
        return AuditVerdict.Allow
    }

    fun record(
        command: VehicleCommand,
        snapshot: VehicleSnapshot?,
        verdict: AuditVerdict,
        nowMillis: Long,
    ): AuditRecord {
        val denial = verdict as? AuditVerdict.Deny
        return AuditRecord(
            riskLevel(command),
            denial?.ruleId,
            denial?.reason,
            denial != null,
            decisionSnapshot(snapshot),
            nowMillis,
        )
    }

    private fun decisionSnapshot(snapshot: VehicleSnapshot?): Map<SignalKey, SignalValue> {
        if (snapshot == null) return emptyMap()
        return decisionKeys.mapNotNull { key -> snapshot.readings[key]?.let { key to it.value } }.toMap()
    }

    private fun trim(value: Double): String = if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()
}

class ExecutionPolicy(
    val catalog: SignalCatalog? = null,
    val snapshot: suspend () -> VehicleSnapshot? = { null },
    val nowMillis: () -> Long = System::currentTimeMillis,
)
