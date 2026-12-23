package io.github.zhangbin002.driveragent.runtime.vehicle

import io.github.zhangbin002.driveragent.domain.vehicle.VehicleCommand as Command
import io.github.zhangbin002.driveragent.ports.vehicle.*

fun isReady(available: Boolean, enabled: Boolean): Boolean = available && enabled

fun atThreshold(a: Int, b: Int, c: Int, d: Int, e: Int, f: Int): Int {
    if (a == 0) return 1
    if (b == 0) return 2
    if (c == 0) return 3
    if (d == 0) return 4
    if (e == 0) return 5
    return if (a > 0 && b > 0 && c > 0 && d > 0) e else f
}
