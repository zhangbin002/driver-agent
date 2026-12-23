package com.driveragent.vehicle.protocol.signal

import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalKind
import com.driveragent.vehicle.domain.vehicle.SignalValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class SignalCatalogCodecTest {
    @Test
    fun decodesCatalogDescriptorsWithDefaultsAndS05Mapping() {
        val catalog = SignalCatalogCodec.decodeCatalog(fixture("/signals/catalog-sample.json"))

        assertEquals(4, catalog.signals.size)
        val speed = requireNotNull(catalog.find(SignalKey("vehicle_speed")))
        assertEquals("车速", speed.displayName)
        assertEquals("driving", speed.domain)
        assertEquals(SignalKind.NUMBER, speed.kind)
        assertEquals("km/h", speed.unit)
        assertEquals(0.0, speed.spec.min)
        assertEquals(220.0, speed.spec.max)
        assertEquals(SignalValue.Number(0.0), speed.spec.defaultValue)
        assertEquals(828375554L, speed.s05.propId)

        val door = requireNotNull(catalog.find(SignalKey("door_pos_front_left")))
        assertTrue(door.spec.settable)
        assertEquals(SignalValue.Flag(false), door.spec.defaultValue)
        assertEquals(910164753L, door.s05.propId)
        assertEquals(1, door.s05.areaId)

        val tire = requireNotNull(catalog.find(SignalKey("tire_pressure_front_left")))
        assertEquals("vc_alias_tire_pressure", tire.s05.psAlias)
        assertEquals(
            listOf("vehicle_speed", "door_pos_front_left", "hvac_fan_speed"),
            catalog.exposed().map { it.key.wireName },
        )

        val fan = requireNotNull(catalog.find(SignalKey("hvac_fan_speed")))
        assertNull(fan.s05.propId)
        assertEquals(SignalValue.Number(0.0), fan.spec.defaultValue)
    }

    @Test
    fun decodesRegistryEntriesWithOptionalPropertyId() {
        val registry = SignalCatalogCodec.decodeRegistry(fixture("/signals/registry-sample.json"))

        assertEquals(3, registry.entries.size)
        val aeb = requireNotNull(registry.find(SignalKey("ADAS/AEBSwitch")))
        assertEquals("辅助驾驶 / AEB 开关", aeb.description)
        assertEquals(218103814L, aeb.propertyId)
        assertNull(registry.find(SignalKey("AC/ACMode"))?.propertyId)
        assertNull(registry.find(SignalKey("missing/topic")))
    }

    @Test
    fun rejectsUnknownSchemaAndKindAndDuplicateKeys() {
        val original = fixture("/signals/catalog-sample.json")
        listOf(
            original.replace("signal-catalog.v1", "signal-catalog.v2"),
            original.replace("\"kind\": \"flag\"", "\"kind\": \"text\""),
            original.replace("door_pos_front_left", "vehicle_speed"),
        ).forEach { text ->
            assertThrows(IllegalArgumentException::class.java) { SignalCatalogCodec.decodeCatalog(text) }
        }
    }

    private fun fixture(path: String): String = requireNotNull(javaClass.getResource(path)).readText()
}
