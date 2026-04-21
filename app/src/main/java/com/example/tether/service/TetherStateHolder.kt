package com.example.tether.service

import com.example.tether.model.TetherState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** Shared state between the foreground service and UI. */
object TetherStateHolder {
    private val _state = MutableStateFlow(TetherState())
    val state: StateFlow<TetherState> = _state

    fun update(transform: (TetherState) -> TetherState) {
        _state.update(transform)
    }
}
