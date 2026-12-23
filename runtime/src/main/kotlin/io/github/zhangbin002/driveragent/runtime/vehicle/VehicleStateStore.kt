package io.github.zhangbin002.driveragent.runtime.vehicle

import io.github.zhangbin002.driveragent.domain.vehicle.VehicleChange
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleSnapshot
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleStateEvent
import io.github.zhangbin002.driveragent.domain.vehicle.VehicleStateReducer
import io.github.zhangbin002.driveragent.ports.vehicle.VehicleStateSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.launch

class VehicleStateStore(source: VehicleStateSource, scope: CoroutineScope) {
    private val snapshot = MutableStateFlow<VehicleSnapshot?>(null)
    private val change = MutableSharedFlow<VehicleChange>()
    val snapshots = snapshot.asStateFlow()
    val changes = change.asSharedFlow()

    init {
        scope.launch {
            source.observe().onCompletion { snapshot.value = null }
                .retryWhen { cause, _ ->
                    if (cause !is java.util.concurrent.CancellationException) delay(RECONNECT_DELAY_MILLIS)
                    cause !is java.util.concurrent.CancellationException
                }.collect(::apply)
        }
    }

    private suspend fun apply(event: VehicleStateEvent) {
        when (event) {
            is VehicleStateEvent.Baseline -> snapshot.value = event.snapshot
            is VehicleStateEvent.Delta -> {
                val previous = snapshot.value ?: return
                val update = VehicleStateReducer.apply(previous, event) ?: return
                snapshot.value = update.after
                if (update.changed.isNotEmpty()) change.emit(update)
            }
        }
    }

    private companion object {
        const val RECONNECT_DELAY_MILLIS = 500L
    }
}
