package com.example.tether.model

/** Represents the high-level tether connection state. */
enum class TetherStatus {
    SCANNING,
    CONNECTED,
    WARNING,
    LOST
}

/** Snapshot of BLE signal and user-facing status. */
data class TetherState(
    val status: TetherStatus = TetherStatus.SCANNING,
    val targetAddress: String? = null,
    val lastDeviceAddress: String? = null,
    val rssi: Int = -120,
    val smoothedRssi: Int = -120,
    val distanceMeters: Double = Double.POSITIVE_INFINITY,
    val lastSeenEpochMillis: Long = 0L,
    val activityLog: String = "", // brief, latest event for UI log
    val availableDevices: List<DiscoveredDevice> = emptyList()
)

/** Raw signal observation from scanner. */
data class SignalReading(
    val macAddress: String?,
    val deviceName: String?,
    val rssi: Int,
    val timestamp: Long = System.currentTimeMillis()
)

/** Simple discovered device snapshot for UI listing. */
data class DiscoveredDevice(
    val address: String,
    val name: String?,
    val rssi: Int,
    val lastSeen: Long = System.currentTimeMillis()
)
