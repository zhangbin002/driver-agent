package com.driveragent.vehicle.domain.vehicle

@JvmInline
value class SignalKey(val wireName: String) {
    override fun toString(): String = wireName
}

enum class SignalKind { FLAG, NUMBER }

data class S05Mapping(
    val psAlias: String? = null,
    val propId: Long? = null,
    val areaId: Int = 0,
)

data class SignalSpec(
    val unit: String = "",
    val min: Double? = null,
    val max: Double? = null,
    val settable: Boolean = false,
    val defaultValue: SignalValue? = null,
    val exposedToModel: Boolean = false,
)

data class SignalDescriptor(
    val key: SignalKey,
    val displayName: String,
    val domain: String,
    val kind: SignalKind,
    val spec: SignalSpec = SignalSpec(),
    val s05: S05Mapping = S05Mapping(),
) {
    val unit: String get() = spec.unit

    fun accepts(value: SignalValue): Boolean = when (kind) {
        SignalKind.FLAG -> value is SignalValue.Flag
        SignalKind.NUMBER -> value is SignalValue.Number
    }

    fun rangeError(value: SignalValue.Number): String? {
        val current = value.value
        val minimum = spec.min
        val maximum = spec.max
        if (!current.isFinite()) return "$displayName must be finite"
        if (minimum != null && current < minimum) return "$displayName must be at least $minimum$unit"
        if (maximum != null && current > maximum) return "$displayName must be at most $maximum$unit"
        return null
    }
}

class SignalCatalog(signals: List<SignalDescriptor>) {
    val signals: List<SignalDescriptor> = signals.toList()
    private val byKey: Map<SignalKey, SignalDescriptor> = signals.associateBy { it.key }

    init {
        require(byKey.size == signals.size) { "Signal catalog contains duplicate keys" }
    }

    fun find(key: SignalKey): SignalDescriptor? = byKey[key]

    fun exposed(): List<SignalDescriptor> = signals.filter { it.spec.exposedToModel }

    fun defaults(): Map<SignalKey, SignalValue> =
        signals.mapNotNull { descriptor -> descriptor.spec.defaultValue?.let { descriptor.key to it } }.toMap()
}

data class SignalRegistryEntry(
    val key: SignalKey,
    val description: String,
    val domain: String,
    val propertyId: Long? = null,
)

class SignalRegistry(entries: List<SignalRegistryEntry>) {
    val entries: List<SignalRegistryEntry> = entries.toList()
    private val byKey: Map<SignalKey, SignalRegistryEntry> = entries.associateBy { it.key }

    init {
        require(byKey.size == entries.size) { "Signal registry contains duplicate topics" }
    }

    fun find(key: SignalKey): SignalRegistryEntry? = byKey[key]
}
