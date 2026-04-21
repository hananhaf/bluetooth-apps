# Dokumentasi Aplikasi Tether (BLE Tracker)

## Ringkasan
Aplikasi Android yang memindai perangkat BLE di sekitar, menampilkan daftar perangkat, dan mengunci pemantauan ke perangkat yang dipilih. Menyajikan kekuatan sinyal (RSSI), estimasi jarak, dan notifikasi foreground.

## Spesifikasi
- Bahasa: Kotlin + Jetpack Compose
- Min SDK: 24; Target/Compile SDK: 36
- Fitur: BLE scan dengan filter opsional Service UUID dan/atau MAC, daftar perangkat terdeteksi, lock target, smoothing RSSI, estimasi jarak, foreground service dengan notifikasi.

## Struktur & Berkas Penting
- [app/src/main/AndroidManifest.xml](app/src/main/AndroidManifest.xml)
  - Izin BLE baru (SCAN/CONNECT), izin legacy (BLUETOOTH/ADMIN) untuk Android 11-, lokasi, foreground service type.
- [app/src/main/java/com/example/tether/MainActivity.kt](app/src/main/java/com/example/tether/MainActivity.kt)
  - Entry Compose, permintaan izin runtime sesuai versi (SCAN/CONNECT pada 12+, lokasi pada 11-), memuat `TetherScreen`.
- [app/src/main/java/com/example/tether/ui/TetherScreen.kt](app/src/main/java/com/example/tether/ui/TetherScreen.kt)
  - UI utama: status kartu, bar kekuatan sinyal, daftar perangkat terdeteksi, field Service UUID opsional, tombol “Mulai Pindai” dan “Kunci ke perangkat terakhir”.
  - Memanggil `viewModel.setScanTarget(mac, serviceUuid)` untuk memulai/lock target.
- [app/src/main/java/com/example/tether/viewmodel/TetherViewModel.kt](app/src/main/java/com/example/tether/viewmodel/TetherViewModel.kt)
  - Jembatan UI ↔ service. Mengirim target MAC/Service UUID ke `TetherForegroundService`.
- [app/src/main/java/com/example/tether/service/TetherForegroundService.kt](app/src/main/java/com/example/tether/service/TetherForegroundService.kt)
  - Foreground service yang memulai/menyetop scan, memproses RSSI, memperbarui state global, menjaga notifikasi.
  - Grace period LOS (10 detik), status CONNECTED/WARNING/LOST, log aktivitas dengan nama perangkat bila ada.
- [app/src/main/java/com/example/tether/ble/BleScannerManager.kt](app/src/main/java/com/example/tether/ble/BleScannerManager.kt)
  - Scanner BLE singleton: filter opsional MAC + Service UUID, mode low-power, StateFlow daftar perangkat terdeteksi, SharedFlow pembacaan RSSI.
  - Jika target MAC sudah di-set, hanya mempertahankan perangkat yang cocok (lock kuat).
- [app/src/main/java/com/example/tether/model/TetherStatus.kt](app/src/main/java/com/example/tether/model/TetherStatus.kt)
  - Model `TetherState` (status, targetAddress, lastDeviceAddress, RSSI, jarak, log, daftar perangkat).
  - `SignalReading` menyimpan MAC, nama perangkat, RSSI, timestamp; `DiscoveredDevice` untuk daftar UI.
- [app/src/main/java/com/example/tether/model/SignalProcessor.kt](app/src/main/java/com/example/tether/model/SignalProcessor.kt)
  - SMA filter untuk smoothing dan fungsi estimasi jarak (log-distance path loss).
- [app/src/main/java/com/example/tether/service/TetherStateHolder.kt](app/src/main/java/com/example/tether/service/TetherStateHolder.kt)
  - MutableStateFlow global untuk berbagi state antara service dan UI.

## Alur Kerja Utama
1) Pengguna menekan **Mulai Pindai** (opsional isi Service UUID):
   - UI → ViewModel → ForegroundService dengan target MAC null & UUID opsional.
   - Service memulai `BleScannerManager.startScanning()`.
2) Scanner memancarkan `SignalReading` + daftar `DiscoveredDevice`:
   - UI menampilkan kartu perangkat terdeteksi.
3) Pengguna menekan **Pilih perangkat ini** pada kartu:
   - UI mengirim target MAC ke service → scanner di-lock ke MAC tersebut.
   - Daftar perangkat disembunyikan; hanya perangkat target yang dipantau.
4) Service smoothing RSSI (SMA), hitung jarak, update state & notifikasi.
5) Jika tidak ada sinyal > 10 detik, status menjadi LOST.

## Snippet Penting
### Memulai scan & lock target (ViewModel → Service)
```kotlin
// viewmodel/TetherViewModel.kt
fun setScanTarget(macAddress: String?, serviceUuid: String?) {
    val intent = Intent(ctx, TetherForegroundService::class.java).apply {
        action = TetherForegroundService.ACTION_START_SERVICE
        putExtra(TetherForegroundService.EXTRA_TARGET_MAC, macAddress)
        putExtra(TetherForegroundService.EXTRA_TARGET_SERVICE_UUID, serviceUuid)
    }
    ctx.startForegroundService(intent)
}
```

### Filter & tracking di scanner
```kotlin
// ble/BleScannerManager.kt
private fun buildFilters(): List<ScanFilter> = mutableListOf<ScanFilter>().apply {
    targetMac?.let { add(ScanFilter.Builder().setDeviceAddress(it).build()) }
    targetServiceUuid?.let { add(ScanFilter.Builder().setServiceUuid(it).build()) }
}

private fun handleResult(result: ScanResult) {
    val macMatches = targetMac?.let { it == result.device.address.uppercase() } ?: true
    val serviceMatches = targetServiceUuid?.let { uuid ->
        result.scanRecord?.serviceUuids?.contains(uuid) == true
    } ?: true
    if (!macMatches || !serviceMatches) return

    val name = result.scanRecord?.deviceName
    _readings.emit(SignalReading(result.device.address, name, result.rssi))

    val entry = DiscoveredDevice(result.device.address, name, result.rssi)
    if (targetMac != null) {
        seenDevices.clear()
        seenDevices[result.device.address] = entry
        _availableDevices.value = listOf(entry)
    } else {
        seenDevices[result.device.address] = entry
        _availableDevices.value = seenDevices.values.toList()
    }
}
```

### Update state dan notifikasi
```kotlin
// service/TetherForegroundService.kt
val nextStatus = when {
    now - reading.timestamp > graceMs -> TetherStatus.LOST
    smoothedRssi > SAFE_RSSI -> TetherStatus.CONNECTED
    smoothedRssi > WARNING_RSSI -> TetherStatus.WARNING
    else -> TetherStatus.LOST
}
TetherStateHolder.update { current ->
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
```

### Estimasi jarak sederhana
```kotlin
// model/SignalProcessor.kt
fun estimateDistance(rssi: Int, txPower: Int = -59, pathLossExponent: Double = 2.0): Double {
    return 10.0.pow((txPower - rssi) / (10 * pathLossExponent))
}
```

## Build & Jalankan
1) `./gradlew assembleDebug` atau langsung Run dari Android Studio.
2) Pastikan Bluetooth aktif.
3) Izin runtime:
   - Android 12+: BLUETOOTH_SCAN, BLUETOOTH_CONNECT (lokasi opsional).
   - Android 11-: Lokasi wajib, Bluetooth/Admin tidak perlu prompt runtime.
4) Install APK debug ke perangkat.

## Demo Cepat untuk Presentasi
1) Buka aplikasi, tap **Mulai Pindai** (Service UUID kosong untuk memindai semua).
2) Lihat daftar perangkat terdeteksi di kartu-kartu; RSSI ditampilkan.
3) Tap **Pilih perangkat ini** pada perangkat target → UI beralih ke status terkunci (target dan perangkat terakhir sama, daftar disembunyikan).
4) Amati perubahan RSSI/jarak saat perangkat digeser menjauh/dekat; status akan berganti CONNECTED/WARNING/LOST sesuai ambang.
5) Tunjukkan notifikasi foreground yang memperbarui target & RSSI.

## Catatan Pengembangan
- Scanner menggunakan `SCAN_MODE_LOW_POWER`; bisa dinaikkan ke `SCAN_MODE_LOW_LATENCY` bila butuh respons lebih cepat.
- Jarak adalah estimasi kasar; kalibrasi `txPower` dan `pathLossExponent` sesuai lingkungan.
- Jika ingin memfilter hanya layanan tertentu, isi Service UUID sebelum memindai.
- Daftar perangkat di-reset setiap kali pemindaian dimulai; ketika target MAC ter-set, daftar dibatasi hanya perangkat itu agar tidak berganti-ganti.
