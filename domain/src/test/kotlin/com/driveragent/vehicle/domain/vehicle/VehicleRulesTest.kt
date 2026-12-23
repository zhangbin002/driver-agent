package com.driveragent.vehicle.domain.vehicle

import org.junit.Assert.assertEquals
import org.junit.Test

class VehicleRulesTest {
    private val catalog = SignalCatalog(
        listOf(
            SignalDescriptor(SignalKey("vehicle_speed"), "车速", "driving", SignalKind.NUMBER, SignalSpec(unit = "km/h")),
            SignalDescriptor(
                SignalKey("door_pos_front_left"),
                "主驾车门",
                "body",
                SignalKind.FLAG,
                spec = SignalSpec(settable = true),
            ),
            SignalDescriptor(
                SignalKey("hvac_fan_speed"), "空调风速", "climate", SignalKind.NUMBER,
                SignalSpec(unit = "档", min = 0.0, max = 8.0, settable = true),
            ),
        ),
    )

    @Test
    fun validatesSetSignalAgainstCatalog() {
        assertEquals(
            "Unknown signal 'missing'",
            VehicleRules.validationError(
                VehicleCommand.SetSignal(SignalKey("missing"), SignalValue.Flag(true)),
                catalog,
            ),
        )
        assertEquals(
            "车速 is read-only",
            VehicleRules.validationError(
                VehicleCommand.SetSignal(SignalKey("vehicle_speed"), SignalValue.Number(1.0)),
                catalog,
            ),
        )
        assertEquals(
            "主驾车门 requires a flag value",
            VehicleRules.validationError(
                VehicleCommand.SetSignal(SignalKey("door_pos_front_left"), SignalValue.Number(1.0)),
                catalog,
            ),
        )
        assertEquals(
            "空调风速 requires a number value",
            VehicleRules.validationError(
                VehicleCommand.SetSignal(SignalKey("hvac_fan_speed"), SignalValue.Flag(true)),
                catalog,
            ),
        )
        assertEquals(
            "空调风速 must be at most 8.0档",
            VehicleRules.validationError(
                VehicleCommand.SetSignal(SignalKey("hvac_fan_speed"), SignalValue.Number(9.0)),
                catalog,
            ),
        )
        assertEquals(
            null,
            VehicleRules.validationError(
                VehicleCommand.SetSignal(SignalKey("hvac_fan_speed"), SignalValue.Number(3.0)),
                catalog,
            ),
        )
        assertEquals(
            null,
            VehicleRules.validationError(
                VehicleCommand.SetSignal(SignalKey("door_pos_front_left"), SignalValue.Flag(true)),
                catalog,
            ),
        )
    }

    @Test
    fun setSignalWithoutCatalogFailsClosed() {
        assertEquals(
            "Unknown signal 'hvac_fan_speed'",
            VehicleRules.validationError(
                VehicleCommand.SetSignal(SignalKey("hvac_fan_speed"), SignalValue.Number(3.0)),
            ),
        )
    }

    @Test
    fun legacyCommandsKeepTheirRules() {
        assertEquals(
            "Seat heating level must be 0–3",
            VehicleRules.validationError(VehicleCommand.SeatHeating(SeatZone.DRIVER, 4), catalog),
        )
        assertEquals(
            "Cabin setpoint must be 16–30 °C",
            VehicleRules.validationError(VehicleCommand.CabinTemperature(31), catalog),
        )
        assertEquals(
            null,
            VehicleRules.validationError(VehicleCommand.SeatHeating(SeatZone.DRIVER, 2), catalog),
        )
    }
}
