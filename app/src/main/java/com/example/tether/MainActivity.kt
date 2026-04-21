package com.example.tether

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.LaunchedEffect
import android.os.Build
import com.example.tether.ui.TetherScreen
import com.example.tether.ui.theme.TetherTheme
import com.example.tether.viewmodel.TetherViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: TetherViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            TetherTheme {
                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions(),
                    onResult = { /* no-op, ViewModel reacts once service runs */ }
                )

                LaunchedEffect(Unit) {
                    val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        arrayOf(
                            Manifest.permission.BLUETOOTH_SCAN,
                            Manifest.permission.BLUETOOTH_CONNECT,
                            Manifest.permission.ACCESS_FINE_LOCATION, // harmless on 12+; kept for consistency
                            Manifest.permission.POST_NOTIFICATIONS
                        )
                    } else {
                        arrayOf(
                            Manifest.permission.ACCESS_FINE_LOCATION // required for BLE scan on API 30
                        )
                    }
                    permissionLauncher.launch(perms)
                }

                Scaffold { innerPadding ->
                    TetherScreen(viewModel = viewModel, innerPadding = innerPadding)
                }
            }
        }
    }
}