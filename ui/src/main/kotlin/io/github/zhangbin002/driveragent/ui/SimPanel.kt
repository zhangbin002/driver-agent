package io.github.zhangbin002.driveragent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.zhangbin002.driveragent.domain.vehicle.SignalValue
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleRules
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleSignal
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
internal fun SimPanel(dependencies: SimPanelDependencies, scope: CoroutineScope) {
    val vehicle by dependencies.vehicleState.collectAsState()
    val workflowsEnabled by dependencies.workflowsEnabled.collectAsState()
    var changingMaster by remember { mutableStateOf(false) }
    val snapshot = vehicle

    Column(
        modifier = Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        ToggleRow("工作流总开关", workflowsEnabled, enabled = !changingMaster) { enabled ->
            changingMaster = true
            scope.launch {
                try {
                    dependencies.onWorkflowsEnabledChange(enabled)
                } finally {
                    changingMaster = false
                }
            }
        }
        HorizontalDivider()
        if (snapshot == null) {
            Text("等待模拟车况…")
        } else {
            VehicleSignals(snapshot) { signal, value -> scope.launch { dependencies.input.setSignal(signal, value) } }
        }
    }
}

@Composable
internal fun ToggleRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun VehicleSignals(snapshot: VehicleSnapshot, onSignal: (VehicleSignal, SignalValue) -> Unit) {
    val occupancy = snapshot.readings[VehicleSignal.PASSENGER_OCCUPIED]?.value as? SignalValue.Flag
    ToggleRow("副驾有人", occupancy?.value == true, enabled = occupancy != null) {
        onSignal(VehicleSignal.PASSENGER_OCCUPIED, SignalValue.Flag(it))
    }
    numericSignals.forEach { control ->
        val reading = snapshot.readings[control.signal]?.value as? SignalValue.Number
        NumberSignal(control, reading?.value) { onSignal(control.signal, SignalValue.Number(it)) }
    }
}

@Composable
private fun NumberSignal(control: NumberControl, value: Double?, onChange: (Double) -> Unit) {
    val display = value?.let { "${it.roundToInt()}${control.unit}" } ?: "—"
    val current = value?.roundToInt()
    Column {
        Text(control.label, style = MaterialTheme.typography.labelLarge)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            NumberButton(control.label, "减少", "−", current != null && current > control.range.first) {
                onChange(checkNotNull(current).minus(1).coerceIn(control.range).toDouble())
            }
            Text(display)
            NumberButton(control.label, "增加", "+", current != null && current < control.range.last) {
                onChange(checkNotNull(current).plus(1).coerceIn(control.range).toDouble())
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

private data class NumberControl(val signal: VehicleSignal, val label: String, val unit: String, val range: IntRange)

private const val MIN_SIMULATED_CABIN_TEMPERATURE = -20
private const val MAX_SIMULATED_CABIN_TEMPERATURE = 60
private val simulatedCabinTemperatures = MIN_SIMULATED_CABIN_TEMPERATURE..MAX_SIMULATED_CABIN_TEMPERATURE

private val numericSignals = listOf(
    NumberControl(VehicleSignal.CABIN_TEMPERATURE, "车内温度", " °C", simulatedCabinTemperatures),
    NumberControl(VehicleSignal.HVAC_SETPOINT, "空调设定温度", " °C", VehicleRules.temperatureRange),
    NumberControl(VehicleSignal.DRIVER_HEATING, "主驾座椅加热", "", VehicleRules.heatingLevels),
    NumberControl(VehicleSignal.PASSENGER_HEATING, "副驾座椅加热", "", VehicleRules.heatingLevels),
)
