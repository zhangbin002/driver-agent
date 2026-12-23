package com.driveragent.vehicle.adapter.files

import android.content.res.AssetManager
import com.driveragent.vehicle.domain.vehicle.SignalCatalog
import com.driveragent.vehicle.domain.vehicle.SignalRegistry
import com.driveragent.vehicle.ports.vehicle.SignalCatalogSource
import com.driveragent.vehicle.protocol.signal.SignalCatalogCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AssetSignalCatalog(private val assets: AssetManager) : SignalCatalogSource {
    override suspend fun loadCatalog(): SignalCatalog = withContext(Dispatchers.IO) {
        SignalCatalogCodec.decodeCatalog(read(CATALOG_PATH))
    }

    override suspend fun loadRegistry(): SignalRegistry = withContext(Dispatchers.IO) {
        SignalCatalogCodec.decodeRegistry(read(REGISTRY_PATH))
    }

    private fun read(path: String): String = assets.open(path).bufferedReader().use { it.readText() }

    private companion object {
        const val CATALOG_PATH = "signals/catalog.json"
        const val REGISTRY_PATH = "signals/registry.json"
    }
}
