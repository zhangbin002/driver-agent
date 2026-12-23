package com.driveragent.vehicle.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.Role
import com.driveragent.vehicle.domain.vehicle.SignalCatalog
import com.driveragent.vehicle.domain.vehicle.SignalKey
import com.driveragent.vehicle.domain.vehicle.VehicleSnapshot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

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
            CatalogSignals(dependencies.catalog, snapshot) { key, value ->
                scope.launch { dependencies.input.setSignal(key, value) }
            }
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
