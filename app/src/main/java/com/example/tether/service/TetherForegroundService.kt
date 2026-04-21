package com.example.tether.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.ParcelUuid
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.example.tether.MainActivity
import com.example.tether.R
import com.example.tether.ble.BleScannerManager
import com.example.tether.model.SignalProcessor
import com.example.tether.model.SignalReading
import com.example.tether.model.TetherState
import com.example.tether.model.TetherStatus
import com.example.tether.model.DiscoveredDevice
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class TetherForegroundService : LifecycleService() {

    private val sma = SignalProcessor.SmaFilter(windowSize = 5)
    private var targetMac: String? = null
    private var targetServiceUuid: ParcelUuid? = null

    override fun onCreate() {
        super.onCreate()
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                stopSelf()
                return START_NOT_STICKY
            }
        }

        targetMac = intent?.getStringExtra(EXTRA_TARGET_MAC)?.uppercase()
        targetServiceUuid = intent?.getStringExtra(EXTRA_TARGET_SERVICE_UUID)?.let { ParcelUuid.fromString(it) }

        startForeground(NOTIFICATION_ID, buildNotification(TetherStateHolder.state.value))
        // Segera kabarkan target baru dan kosongkan daftar perangkat agar UI tidak menampilkan pilihan lain
        TetherStateHolder.update { current ->
            current.copy(
                targetAddress = targetMac ?: current.targetAddress,
                availableDevices = emptyList()
            )
        }
        startScanning()
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        BleScannerManager.stopScanning()
    }

    private fun startScanning() {
        BleScannerManager.startScanning(this, targetMac, targetServiceUuid)

        lifecycleScope.launch {
            BleScannerManager.readings().collectLatest { reading ->
                val smoothed = sma.push(reading.rssi)
                val distance = SignalProcessor.estimateDistance(smoothed)
                updateState(reading, smoothed, distance)
            }
        }

        lifecycleScope.launch {
            BleScannerManager.availableDevices().collectLatest { devices ->
                TetherStateHolder.update { current ->
                    current.copy(availableDevices = devices)
                }
            }
        }

        lifecycleScope.launch {
            while (true) {
                delay(2_000)
                val now = System.currentTimeMillis()
                val current = TetherStateHolder.state.value
                if (current.lastSeenEpochMillis == 0L) continue
                if (now - current.lastSeenEpochMillis > GRACE_PERIOD_SECONDS * 1000) {
                    TetherStateHolder.update {
                        it.copy(status = TetherStatus.LOST)
                    }
                    val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    manager.notify(NOTIFICATION_ID, buildNotification(TetherStateHolder.state.value))
                }
            }
        }
    }

    private fun updateState(reading: SignalReading, smoothedRssi: Int, distance: Double) {
        val now = System.currentTimeMillis()
        val graceMs = GRACE_PERIOD_SECONDS * 1000

        TetherStateHolder.update { current ->
            val nextStatus = when {
                now - reading.timestamp > graceMs -> TetherStatus.LOST
                smoothedRssi > SAFE_RSSI -> TetherStatus.CONNECTED
                smoothedRssi > WARNING_RSSI -> TetherStatus.WARNING
                else -> TetherStatus.LOST
            }

            current.copy(
                status = nextStatus,
                targetAddress = targetMac ?: current.targetAddress,
                lastDeviceAddress = reading.macAddress ?: current.lastDeviceAddress,
                rssi = reading.rssi,
                smoothedRssi = smoothedRssi,
                distanceMeters = distance,
                lastSeenEpochMillis = reading.timestamp,
                activityLog = "Sinyal ${smoothedRssi} dBm @ ${"%.2f".format(distance)} m dari ${reading.deviceName ?: reading.macAddress ?: "perangkat"}"
            )
        }

        lifecycleScope.launch {
            withContext(Dispatchers.Default) {
                val updatedState = TetherStateHolder.state.value
                val notification = buildNotification(updatedState)
                val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                manager.notify(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Tether Monitoring",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(state: TetherState): Notification {
        val tapIntent = Intent(this, MainActivity::class.java)
        val pending = PendingIntent.getActivity(
            this,
            0,
            tapIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val statusText = when (state.status) {
            TetherStatus.CONNECTED -> "Connected"
            TetherStatus.WARNING -> "Signal weak"
            TetherStatus.LOST -> "Device lost"
            TetherStatus.SCANNING -> "Scanning"
        }

        val content = "${state.targetAddress ?: state.lastDeviceAddress ?: "No device"} • ${state.smoothedRssi} dBm"

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Tether status: $statusText")
            .setContentText(content)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pending)
            .build()
    }

    companion object {
        const val ACTION_START_SERVICE = "com.example.tether.ACTION_START_SERVICE"
        const val ACTION_STOP_SERVICE = "com.example.tether.ACTION_STOP_SERVICE"
        const val EXTRA_TARGET_MAC = "extra_target_mac"
        const val EXTRA_TARGET_SERVICE_UUID = "extra_target_service_uuid"

        private const val CHANNEL_ID = "tether_monitoring_channel"
        private const val NOTIFICATION_ID = 1001
        private const val GRACE_PERIOD_SECONDS = 10
        private const val SAFE_RSSI = -70
        private const val WARNING_RSSI = -85
    }
}
