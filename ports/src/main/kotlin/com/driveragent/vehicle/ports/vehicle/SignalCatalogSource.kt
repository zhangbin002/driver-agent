package com.driveragent.vehicle.ports.vehicle

import com.driveragent.vehicle.domain.vehicle.SignalCatalog
import com.driveragent.vehicle.domain.vehicle.SignalRegistry

interface SignalCatalogSource {
    suspend fun loadCatalog(): SignalCatalog

    suspend fun loadRegistry(): SignalRegistry
}
