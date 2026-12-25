package com.usbsmartconnect.app.domain.usecase

import com.usbsmartconnect.app.domain.model.LinkKind
import com.usbsmartconnect.app.domain.model.PortState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/** Debounces a flapping cable: a link kind counts only after it has held for its settle time. */
class LinkSettler(scope: CoroutineScope, readings: Flow<Pair<LinkKind, PortState>>) {
    private val epoch = MutableStateFlow(0)
    private val _link = MutableStateFlow<LinkKind?>(null)
    val link: StateFlow<LinkKind?> = _link.asStateFlow()

    init {
        scope.launch {
            // collectLatest restarts the delay on every change, including progress of the enumeration.
            combine(epoch, readings, ::Pair).distinctUntilChanged().collectLatest { (_, reading) ->
                val kind = reading.first
                if (kind != _link.value) {
                    delay(ClassifyLink.settleMillis(kind))
                    _link.value = kind
                }
            }
        }
    }

    /** Forgets the settled value, so the current link is reported again even if it is the same kind. */
    fun restart() {
        _link.value = null
        epoch.value++
    }
}
