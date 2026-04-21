package com.example.tether.viewmodel

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.tether.model.TetherState
import com.example.tether.service.TetherForegroundService
import com.example.tether.service.TetherStateHolder
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class TetherViewModel(application: Application) : AndroidViewModel(application) {

    val uiState: StateFlow<TetherState> = TetherStateHolder.state
        .map { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, TetherState())

    fun setScanTarget(macAddress: String?, serviceUuid: String?) {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, TetherForegroundService::class.java).apply {
            action = TetherForegroundService.ACTION_START_SERVICE
            putExtra(TetherForegroundService.EXTRA_TARGET_MAC, macAddress)
            putExtra(TetherForegroundService.EXTRA_TARGET_SERVICE_UUID, serviceUuid)
        }
        ctx.startForegroundService(intent)
    }

    fun stopService() {
        val ctx = getApplication<Application>()
        val intent = Intent(ctx, TetherForegroundService::class.java).apply {
            action = TetherForegroundService.ACTION_STOP_SERVICE
        }
        ctx.startService(intent)
    }
}
