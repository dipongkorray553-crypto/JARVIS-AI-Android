package com.jarvisai.assistant.ui.components

import com.jarvisai.assistant.domain.termux.TermuxConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Shared, real Termux gateway connection state. It is written only by the
 * settings/chat layer from actual request outcomes, and read by the dashboard
 * and diagnostics screens so every surface shows the same truth.
 */
object TermuxConnectionBus {
    private val _state = MutableStateFlow(TermuxConnectionState())
    val state: StateFlow<TermuxConnectionState> = _state.asStateFlow()

    fun update(newState: TermuxConnectionState) {
        _state.value = newState
    }
}
