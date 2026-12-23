package io.github.zhangbin002.driveragent.runtimefake

import io.github.zhangbin002.driveragent.adapter.vehiclesim.VehicleSimulator as Simulator
import io.github.zhangbin002.driveragent.application.*
import io.github.zhangbin002.driveragent.unowned.Facade

fun tooManyParameters(a: Int, b: Int, c: Int, d: Int, e: Int, f: Int, g: Int) = a

fun branching(value: Int): Int {
    if (value == 0) return 0 else println(value)
    if (value == 1) return 1 else println(value)
    if (value == 2) return 2 else println(value)
    if (value == 3) return 3 else println(value)
    if (value == 4) return 4 else println(value)
    if (value == 5) return 5 else println(value)
    if (value == 6) return 6 else println(value)
    if (value == 7) println(value)
    while (value == 8) println(value)
    if (value == 9) println(value)
    return -1
}
