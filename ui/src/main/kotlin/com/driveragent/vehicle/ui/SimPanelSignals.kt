package com.driveragent.vehicle.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.driveragent.vehicle.domain.vehicle.SignalCatalog
import com.driveragent.vehicle.domain.vehicle.SignalDescriptor
import com.driveragent.vehicle.domain.vehicle.SignalKind
import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.SignalValue
import com.driveragent.vehicle.domain.vehicle.VehicleSnapshot

@Composable
internal fun CatalogSignals(
    catalog: SignalCatalog,
    snapshot: VehicleSnapshot,
    onSignal: (SignalKey, SignalValue) -> Unit,
) {
    catalog.signals.groupBy(SignalDescriptor::domain).forEach { (domain, descriptors) ->
        Text(domainLabel(domain), style = MaterialTheme.typography.titleSmall)
        descriptors.forEach { descriptor ->
            SignalRow(descriptor, snapshot, onSignal)
        }
    }
}

private fun domainLabel(domain: String) = when (domain) {
    "driving" -> "行驶"
    "energy" -> "能耗"
    "body" -> "车身"
    "tire" -> "胎压"
    "climate" -> "空调"
    "seat" -> "座椅"
    "light" -> "灯光"
    else -> domain
}

@Composable
private fun SignalRow(
    descriptor: SignalDescriptor,
    snapshot: VehicleSnapshot,
    onSignal: (SignalKey, SignalValue) -> Unit,
) {
    val reading = snapshot.readings[descriptor.key]?.value
    when (descriptor.kind) {
        SignalKind.FLAG -> ToggleRow(
            descriptor.displayName,
            (reading as? SignalValue.Flag)?.value == true,
            enabled = reading != null,
        ) { onSignal(descriptor.key, SignalValue.Flag(it)) }
        SignalKind.NUMBER -> NumberSignal(
            descriptor,
            (reading as? SignalValue.Number)?.value,
        ) { onSignal(descriptor.key, SignalValue.Number(it)) }
    }
}

@Composable
private fun NumberSignal(descriptor: SignalDescriptor, value: Double?, onChange: (Double) -> Unit) {
    val display = value?.let { "${formatValue(it)}${descriptor.unit}" } ?: "—"
    Column {
        Text(descriptor.displayName, style = MaterialTheme.typography.labelLarge)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberButton(descriptor.displayName, "减少", "−", value != null && canDecrease(descriptor, value)) {
                onChange(stepDown(descriptor, checkNotNull(value)))
            }
            Text(display)
            NumberButton(descriptor.displayName, "增加", "+", value != null && canIncrease(descriptor, value)) {
                onChange(stepUp(descriptor, checkNotNull(value)))
            }
        }
    }
}

@Composable
private fun NumberButton(label: String, action: String, mark: String, enabled: Boolean, onClick: () -> Unit) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = Modifier.semantics {
        contentDescription = "$action$label"
    }) { Text(mark) }
}

private fun canDecrease(descriptor: SignalDescriptor, value: Double): Boolean {
    val minimum = descriptor.spec.min ?: return true
    return value > minimum
}

private fun canIncrease(descriptor: SignalDescriptor, value: Double): Boolean {
    val maximum = descriptor.spec.max ?: return true
    return value < maximum
}

private fun stepDown(descriptor: SignalDescriptor, value: Double): Double =
    (value - 1.0).coerceAtLeast(descriptor.spec.min ?: Double.NEGATIVE_INFINITY)

private fun stepUp(descriptor: SignalDescriptor, value: Double): Double =
    (value + 1.0).coerceAtMost(descriptor.spec.max ?: Double.POSITIVE_INFINITY)

private fun formatValue(value: Double): String =
    if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
