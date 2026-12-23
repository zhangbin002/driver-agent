package io.github.zhangbin002.driveragent.domain.vehicle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VehicleStateReducerTest {
    private val signal = VehicleSignal.PASSENGER_OCCUPIED
    private val initial = VehicleSnapshot(2, mapOf(signal to VehicleReading(SignalValue.Flag(false), 20)))

    @Test
    fun repeatRefreshesTimestampWithoutProducingAnEdge() {
        val delta = VehicleStateEvent.Delta(3, mapOf(signal to VehicleReading(SignalValue.Flag(false), 21)))
        val change = requireNotNull(VehicleStateReducer.apply(initial, delta))
        assertEquals(emptySet<VehicleSignal>(), change.changed)
        assertEquals(21L, change.after.readings.getValue(signal).atMillis)
    }

    @Test
    fun staleVersionAndStaleReadingCannotUndoNewerState() {
        val readings = mapOf(signal to VehicleReading(SignalValue.Flag(true), 19))
        assertNull(VehicleStateReducer.apply(initial, VehicleStateEvent.Delta(1, readings)))
        val change = requireNotNull(VehicleStateReducer.apply(initial, VehicleStateEvent.Delta(3, readings)))
        assertEquals(initial.readings, change.after.readings)
        assertEquals(emptySet<VehicleSignal>(), change.changed)
    }
}
