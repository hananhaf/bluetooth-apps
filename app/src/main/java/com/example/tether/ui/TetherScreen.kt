package com.example.tether.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.tether.model.TetherState
import com.example.tether.model.TetherStatus
import com.example.tether.model.DiscoveredDevice
import com.example.tether.viewmodel.TetherViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TetherScreen(viewModel: TetherViewModel, innerPadding: PaddingValues) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var targetServiceUuid by remember { mutableStateOf("") }

    LaunchedEffect(state.status) {
        // Placeholder for snackbars/logs if needed later.
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        StatusCard(state)

        SignalStrength(state)

        DevicePicker(
            devices = if (state.targetAddress != null) emptyList() else state.availableDevices,
            onPick = { device ->
                targetServiceUuid = ""
                viewModel.setScanTarget(device.address, null)
            }
        )

        OutlinedTextField(
            value = targetServiceUuid,
            onValueChange = { targetServiceUuid = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Service UUID (opsional)") },
            singleLine = true
        )

        Button(
            onClick = { viewModel.setScanTarget(null, targetServiceUuid.ifBlank { null }) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = "Mulai Pindai")
        }

        Button(
            onClick = {
                state.lastDeviceAddress?.let { addr ->
                    viewModel.setScanTarget(addr, targetServiceUuid.ifBlank { null })
                }
            },
            enabled = state.lastDeviceAddress != null,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(text = "Kunci ke perangkat terakhir")
        }

        ActivityLog(state)
    }
}

@Composable
private fun DevicePicker(
    devices: List<DiscoveredDevice>,
    onPick: (DiscoveredDevice) -> Unit
) {
    if (devices.isEmpty()) return

    Text(text = "Pilih perangkat yang terdeteksi")
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(devices) { device ->
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(text = device.name ?: "Tidak dikenal")
                    Text(text = "Alamat: ${device.address}")
                    Text(text = "RSSI: ${device.rssi} dBm")
                    Button(onClick = { onPick(device) }, modifier = Modifier.fillMaxWidth()) {
                        Text("Pilih perangkat ini")
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusCard(state: TetherState) {
    val title = when (state.status) {
        TetherStatus.CONNECTED -> "Terhubung"
        TetherStatus.WARNING -> "Peringatan: sinyal lemah"
        TetherStatus.LOST -> "Perangkat hilang"
        TetherStatus.SCANNING -> "Memindai..."
    }
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = title)
            Text(text = "Target: ${state.targetAddress ?: "Belum dikunci"}")
            Text(text = "Perangkat terakhir: ${state.lastDeviceAddress ?: "Belum ada"}")
            Text(text = "RSSI: ${state.smoothedRssi} dBm")
            Text(text = "Jarak perkiraan: ${"%.2f".format(state.distanceMeters)} m")
        }
    }
}

@Composable
private fun SignalStrength(state: TetherState) {
    val normalized = ((state.smoothedRssi + 100) / 70f).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = "Kekuatan sinyal")
        LinearProgressIndicator(
            progress = normalized,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ActivityLog(state: TetherState) {
    val lastSeen = if (state.lastSeenEpochMillis > 0) {
        val df = SimpleDateFormat("HH:mm:ss", Locale.US)
        df.format(Date(state.lastSeenEpochMillis))
    } else "Belum pernah"

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(text = "Terakhir terlihat: $lastSeen")
            Text(text = state.activityLog.ifBlank { "Menunggu data..." })
        }
    }
}
