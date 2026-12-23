package com.driveragent.vehicle.protocol.signal

import com.driveragent.vehicle.domain.vehicle.S05Mapping
import com.driveragent.vehicle.domain.vehicle.SignalCatalog
import com.driveragent.vehicle.domain.vehicle.SignalDescriptor
import com.driveragent.vehicle.domain.vehicle.SignalKind
import com.driveragent.vehicle.domain.vehicle.SignalSpec
import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalRegistry
import com.driveragent.vehicle.domain.vehicle.SignalRegistryEntry
import com.driveragent.vehicle.domain.vehicle.SignalValue
import com.driveragent.vehicle.protocol.workflow.array
import com.driveragent.vehicle.protocol.workflow.optional
import com.driveragent.vehicle.protocol.workflow.asObject
import com.driveragent.vehicle.protocol.workflow.parseObject
import com.driveragent.vehicle.protocol.workflow.string
import com.driveragent.vehicle.protocol.workflow.toSignalValue
import kotlinx.serialization.json.JsonObject

object SignalCatalogCodec {
    private const val CATALOG_SCHEMA = "signal-catalog.v1"
    private const val REGISTRY_SCHEMA = "signal-registry.v1"

    fun decodeCatalog(text: String): SignalCatalog {
        val root = parseObject(text)
        require(root.string("schema") == CATALOG_SCHEMA) { "Unsupported signal catalog schema" }
        return SignalCatalog(root.array("signals").map { it.asObject("signal").toDescriptor() })
    }

    fun decodeRegistry(text: String): SignalRegistry {
        val root = parseObject(text)
        require(root.string("schema") == REGISTRY_SCHEMA) { "Unsupported signal registry schema" }
        return SignalRegistry(root.array("signals").map { it.asObject("signal").toRegistryEntry() })
    }

    private fun JsonObject.toRegistryEntry() = SignalRegistryEntry(
        key = SignalKey(string("topic")),
        description = optString("description"),
        domain = optString("domain"),
        propertyId = optLong("propertyId"),
    )

    private fun JsonObject.toDescriptor() = SignalDescriptor(
        key = SignalKey(string("key")),
        displayName = string("displayName"),
        domain = string("domain"),
        kind = decodeKind(string("kind")),
        spec = SignalSpec(
            unit = optString("unit"),
            min = optDouble("min"),
            max = optDouble("max"),
            settable = optBoolean("settable"),
            defaultValue = defaultValue(),
            exposedToModel = optBoolean("exposed"),
        ),
        s05 = s05Mapping(),
    )

    private fun decodeKind(name: String) = when (name) {
        "flag" -> SignalKind.FLAG
        "number" -> SignalKind.NUMBER
        else -> throw IllegalArgumentException("Unknown signal kind '$name'")
    }

    private fun JsonObject.defaultValue(): SignalValue? {
        val primitive = primitiveOrNull("default") ?: return null
        if (primitive.isString) return null
        return runCatching { primitive.toSignalValue() }.getOrNull()
    }

    private fun JsonObject.s05Mapping(): S05Mapping {
        val mapping = optional("s05")?.asObject("s05") ?: return S05Mapping()
        return S05Mapping(
            psAlias = mapping.optString("psAlias").ifEmpty { null },
            propId = mapping.optLong("propId"),
            areaId = mapping.optInt("areaId"),
        )
    }

}
