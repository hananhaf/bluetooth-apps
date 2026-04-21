package com.example.tether.ble

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import com.example.tether.model.SignalReading
import com.example.tether.model.DiscoveredDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.LinkedHashMap

/**
 * Singleton BLE scanner using low-power settings and optional Service UUID filter.
 */
object BleScannerManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _isScanning = MutableStateFlow(false)
    private val _readings = MutableSharedFlow<SignalReading>(
        replay = 0,
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    private val _availableDevices = MutableStateFlow<List<DiscoveredDevice>>(emptyList())

    private var scanner: BluetoothLeScanner? = null
    private var scanCallback: ScanCallback? = null
    private var targetMac: String? = null
    private var targetServiceUuid: ParcelUuid? = null
    private val seenDevices = LinkedHashMap<String, DiscoveredDevice>()

    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()
    fun readings(): SharedFlow<SignalReading> = _readings.asSharedFlow()
    fun availableDevices(): StateFlow<List<DiscoveredDevice>> = _availableDevices.asStateFlow()

    fun startScanning(
        context: Context,
        macAddress: String?,
        serviceUuid: ParcelUuid?,
        scanMode: Int = ScanSettings.SCAN_MODE_LOW_POWER
    ) {
        if (_isScanning.value) return
        if (!hasPermissions(context)) return

        targetMac = macAddress?.uppercase()
        targetServiceUuid = serviceUuid
        seenDevices.clear()
        _availableDevices.value = emptyList()

        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
        val adapter = btManager.adapter ?: return
        scanner = adapter.bluetoothLeScanner ?: return

        val filters = buildFilters()
        val settings = ScanSettings.Builder()
            .setScanMode(scanMode)
            .build()

        scanCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                handleResult(result)
            }

            override fun onBatchScanResults(results: MutableList<ScanResult>) {
                results.forEach { handleResult(it) }
            }
        }

        scanner?.startScan(filters, settings, scanCallback)
        _isScanning.value = true
    }

    fun stopScanning() {
        scanner?.stopScan(scanCallback)
        _isScanning.value = false
        seenDevices.clear()
        _availableDevices.value = emptyList()
        scanCallback = null
    }

    private fun buildFilters(): List<ScanFilter> {
        val filters = mutableListOf<ScanFilter>()
        targetMac?.let { mac ->
            filters += ScanFilter.Builder().setDeviceAddress(mac).build()
        }
        targetServiceUuid?.let { uuid ->
            filters += ScanFilter.Builder().setServiceUuid(uuid).build()
        }
        return filters
    }

    private fun handleResult(result: ScanResult) {
        val macMatches = targetMac?.let { it == result.device.address.uppercase() } ?: true
        val serviceMatches = targetServiceUuid?.let { uuid ->
            result.scanRecord?.serviceUuids?.contains(uuid) == true
        } ?: true

        if (!macMatches || !serviceMatches) return

        scope.launch {
            val name = result.scanRecord?.deviceName
            _readings.emit(
                SignalReading(
                    macAddress = result.device.address,
                    deviceName = name,
                    rssi = result.rssi
                )
            )

            val key = result.device.address
            val updated = DiscoveredDevice(
                address = key,
                name = name,
                rssi = result.rssi,
                lastSeen = System.currentTimeMillis()
            )
            // Jika terkunci ke targetMac, hanya simpan perangkat yang cocok
            if (targetMac != null) {
                seenDevices.clear()
                seenDevices[key] = updated
                _availableDevices.value = listOf(updated)
            } else {
                seenDevices[key] = updated
                _availableDevices.value = seenDevices.values.toList()
            }
        }
    }

    private fun hasPermissions(context: Context): Boolean {
        val isSPlus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        val required = if (isSPlus) {
            listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            listOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN,
                Manifest.permission.ACCESS_FINE_LOCATION
            )
        }

        return required.all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }
}
