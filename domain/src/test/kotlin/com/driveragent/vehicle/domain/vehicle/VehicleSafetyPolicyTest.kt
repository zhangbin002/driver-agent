package com.driveragent.vehicle.domain.vehicle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VehicleSafetyPolicyTest {
    private val now = 100_000L
    private val door = VehicleCommand.SetSignal(SignalKey("door_pos_front_left"), SignalValue.Flag(true))
    private val fan =
        VehicleCommand.SetSignal(SignalKey("hvac_fan_speed"), SignalValue.Number(3.0))

    @Test
    fun classifiesRiskBySignalPrefix() {
        assertEquals(CommandRiskLevel.HIGH, VehicleSafetyPolicy.riskLevel(SignalKey("door_pos_front_left")))
        assertEquals(CommandRiskLevel.HIGH, VehicleSafetyPolicy.riskLevel(SignalKey("trunk_pos")))
        assertEquals(CommandRiskLevel.MEDIUM, VehicleSafetyPolicy.riskLevel(SignalKey("head_light_switch")))
        assertEquals(CommandRiskLevel.MEDIUM, VehicleSafetyPolicy.riskLevel(SignalKey("rear_fog_lamp_switch")))
        assertEquals(CommandRiskLevel.LOW, VehicleSafetyPolicy.riskLevel(SignalKey("hvac_fan_speed")))
        assertEquals(CommandRiskLevel.LOW, VehicleSafetyPolicy.riskLevel(VehicleCommand.CabinTemperature(22)))
        val lowRisk = VehicleCommand.SetSignal(SignalKey("sunroof_pos"), SignalValue.Flag(true))
        assertEquals(CommandRiskLevel.LOW, VehicleSafetyPolicy.riskLevel(lowRisk))
    }

    @Test
    fun deniesHighRiskCommandsWhileDrivingAndAllowsWhenStationary() {
        val expected = AuditVerdict.Deny(
            VehicleSafetyPolicy.SPEED_LOCKOUT,
            "当前车速 42 km/h，行驶中禁止车门或后备箱操作",
        )
        assertEquals(expected, VehicleSafetyPolicy.audit(door, snapshot(42.0), now))
        assertEquals(AuditVerdict.Allow, VehicleSafetyPolicy.audit(door, snapshot(0.9), now))
        assertEquals(
            AuditVerdict.Allow,
            VehicleSafetyPolicy.audit(door, snapshot(0.0), now),
        )
    }

    @Test
    fun deniesHighRiskCommandsWithoutSpeedOrWithStaleSpeed() {
        val expected = AuditVerdict.Deny(
            VehicleSafetyPolicy.SPEED_LOCKOUT,
            "车速状态未知，暂不允许车门或后备箱操作",
        )
        assertEquals(AuditVerdict.Allow, VehicleSafetyPolicy.audit(door, null, now))
        assertEquals(expected, VehicleSafetyPolicy.audit(door, emptySnapshot(), now))
        assertEquals(expected, VehicleSafetyPolicy.audit(door, staleSnapshot(), now))
    }

    @Test
    fun allowsLowAndMediumRiskAndLegacyCommandsRegardlessOfSpeed() {
        assertEquals(AuditVerdict.Allow, VehicleSafetyPolicy.audit(fan, snapshot(120.0), now))
        val driving = snapshot(120.0)
        assertEquals(
            AuditVerdict.Allow,
            VehicleSafetyPolicy.audit(VehicleCommand.SeatHeating(SeatZone.DRIVER, 2), driving, now),
        )
        assertEquals(
            AuditVerdict.Allow,
            VehicleSafetyPolicy.audit(VehicleCommand.CabinTemperature(22), driving, now),
        )
    }

    @Test
    fun recordsRiskLevelDecisionSnapshotAndVerdict() {
        val denial = VehicleSafetyPolicy.audit(door, snapshot(42.0), now)
        val record = VehicleSafetyPolicy.record(door, snapshot(42.0), denial, now)

        assertEquals(CommandRiskLevel.HIGH, record.riskLevel)
        assertEquals(VehicleSafetyPolicy.SPEED_LOCKOUT, record.ruleId)
        assertTrue(record.denied)
        assertEquals(
            mapOf(
                SignalKey("vehicle_speed") to SignalValue.Number(42.0),
                SignalKey("vehicle_gear") to SignalValue.Number(3.0),
            ),
            record.decisionSnapshot,
        )
        assertEquals(now, record.atMillis)

        val allowed = VehicleSafetyPolicy.record(fan, snapshot(5.0), AuditVerdict.Allow, now)
        assertEquals(CommandRiskLevel.LOW, allowed.riskLevel)
        assertFalse(allowed.denied)
    }

    private fun snapshot(speed: Double) = VehicleSnapshot(
        1,
        mapOf(
            SignalKey("vehicle_speed") to VehicleReading(SignalValue.Number(speed), now),
            SignalKey("vehicle_gear") to VehicleReading(SignalValue.Number(3.0), now),
        ),
    )

    private fun staleSnapshot() = VehicleSnapshot(
        1,
        mapOf(SignalKey("vehicle_speed") to VehicleReading(SignalValue.Number(42.0), now - 60_000L)),
    )

    private fun emptySnapshot() = VehicleSnapshot(1, emptyMap())
}
