package com.driveragent.vehicle.domain.vehicle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalCatalogTest {
    private val speed = SignalDescriptor(
        SignalKey("vehicle_speed"), "车速", "driving", SignalKind.NUMBER,
        SignalSpec(
                unit = "km/h",
                min = 0.0,
                max = 220.0,
                defaultValue = SignalValue.Number(0.0),
                exposedToModel = true,
            ),
    )
    private val door = SignalDescriptor(
        SignalKey("door_pos_front_left"), "主驾车门", "body", SignalKind.FLAG,
        SignalSpec(settable = true, defaultValue = SignalValue.Flag(false), exposedToModel = true),
    )
    private val tire = SignalDescriptor(
        SignalKey("tire_pressure_front_left"), "左前胎压", "tire", SignalKind.NUMBER,
        SignalSpec(unit = "bar", min = 0.0, max = 5.0, defaultValue = SignalValue.Number(2.5)),
    )
    private val catalog = SignalCatalog(listOf(speed, door, tire))

    @Test
    fun looksUpDescriptorsAndDefaults() {
        assertEquals(speed, catalog.find(SignalKey("vehicle_speed")))
        assertEquals(null, catalog.find(SignalKey("missing")))
        assertEquals(
            mapOf(
                SignalKey("vehicle_speed") to SignalValue.Number(0.0),
                SignalKey("door_pos_front_left") to SignalValue.Flag(false),
                SignalKey("tire_pressure_front_left") to SignalValue.Number(2.5),
            ),
            catalog.defaults(),
        )
    }

    @Test
    fun exposedFiltersModelFacingSignals() {
        assertEquals(listOf(speed.key, door.key), catalog.exposed().map(SignalDescriptor::key))
    }

    @Test
    fun rejectsDuplicateKeys() {
        assertThrows(IllegalArgumentException::class.java) { SignalCatalog(listOf(speed, speed)) }
        assertTrue(catalog.signals.size == 3)
    }

    @Test
    fun descriptorValidatesKindAndRange() {
        assertTrue(speed.accepts(SignalValue.Number(1.0)))
        assertEquals(false, speed.accepts(SignalValue.Flag(true)))
        assertEquals("车速 must be at most 220.0km/h", speed.rangeError(SignalValue.Number(221.0)))
        assertEquals("车速 must be at least 0.0km/h", speed.rangeError(SignalValue.Number(-1.0)))
        assertEquals(null, speed.rangeError(SignalValue.Number(42.0)))
    }
}
