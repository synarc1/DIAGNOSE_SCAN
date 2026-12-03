package com.synarc.autoar

import android.bluetooth.BluetoothAdapter
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel

private val AutoARBackground = Color(0xFF101820)
private val AutoARCard = Color(0xFF1D2935)
private val AutoARAccent = Color(0xFF42D6A4)
private val AutoARMuted = Color(0xFF9EADB8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                AutoARScreen()
            }
        }
    }
}

@Composable
private fun AutoARScreen(viewModel: ObdViewModel = viewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onBluetoothPermissionResult(granted)
    }
    val bluetoothEnableLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshDevices()
    }

    LaunchedEffect(Unit) {
        val hasPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.BLUETOOTH_CONNECT,
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        viewModel.onBluetoothPermissionResult(hasPermission)
        if (!hasPermission) {
            permissionLauncher.launch(android.Manifest.permission.BLUETOOTH_CONNECT)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = AutoARBackground) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "AutoAR",
                fontSize = 34.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
            )
            Text(
                text = "SYNARC SOLUTIONS",
                fontSize = 12.sp,
                color = AutoARAccent,
                letterSpacing = 3.sp,
            )
            Text(
                text = "Vehicle Intelligence & AR Diagnostics",
                color = Color.LightGray,
                fontSize = 16.sp,
            )

            ConnectionCard(
                state = state,
                onRequestPermission = {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        permissionLauncher.launch(android.Manifest.permission.BLUETOOTH_CONNECT)
                    }
                },
                onEnableBluetooth = {
                    bluetoothEnableLauncher.launch(
                        android.content.Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
                    )
                },
                onRefresh = viewModel::refreshDevices,
                onSelect = viewModel::selectDevice,
                onConnect = viewModel::connectSelectedDevice,
                onDisconnect = viewModel::disconnect,
            )

            DiagnosticConsole(
                state = state,
                onSendTestCommand = viewModel::sendTestCommand,
            )

            Text(
                text = "AUTOAR  |  VERSION 1.0",
                color = Color.Gray,
                fontSize = 11.sp,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
    }
}

@Composable
private fun ConnectionCard(
    state: ObdUiState,
    onRequestPermission: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onRefresh: () -> Unit,
    onSelect: (String) -> Unit,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
) {
    SectionCard {
        Text(
            text = "OBD-II CONNECTION",
            color = AutoARAccent,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(
                color = when (state.bluetoothAvailability) {
                    BluetoothAvailability.ENABLED -> AutoARAccent
                    BluetoothAvailability.DISABLED -> Color(0xFFFFC857)
                    BluetoothAvailability.UNAVAILABLE, null -> Color(0xFFFF6B6B)
                }
            )
            Text(
                text = when {
                    !state.permissionGranted -> "Bluetooth permission required"
                    state.bluetoothAvailability == null -> "Bluetooth status not checked"
                    state.bluetoothAvailability == BluetoothAvailability.ENABLED -> "Bluetooth enabled"
                    state.bluetoothAvailability == BluetoothAvailability.DISABLED -> "Bluetooth disabled"
                    else -> "Bluetooth unavailable"
                },
                color = Color.LightGray,
                fontSize = 13.sp,
            )
        }

        if (!state.permissionGranted) {
            OutlinedButton(
                onClick = onRequestPermission,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Grant Bluetooth permission")
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = onRefresh,
                enabled = state.permissionGranted && !state.isRefreshing,
                modifier = Modifier.weight(1f),
            ) {
                Text(if (state.isRefreshing) "Refreshing…" else "Refresh paired devices")
            }
            if (state.bluetoothAvailability == BluetoothAvailability.DISABLED) {
                OutlinedButton(onClick = onEnableBluetooth) {
                    Text("Enable")
                }
            }
        }

        if (state.permissionGranted &&
            state.bluetoothAvailability == BluetoothAvailability.ENABLED &&
            state.devices.isEmpty() && !state.isRefreshing
        ) {
            Text(
                text = "No paired devices found. Pair your ELM327 adapter in Android Bluetooth settings, then refresh.",
                color = AutoARMuted,
                fontSize = 13.sp,
            )
        }

        state.devices.forEach { device ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(device.address) },
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF243341)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(
                        selected = state.selectedAddress == device.address,
                        onClick = { onSelect(device.address) },
                    )
                    Column(modifier = Modifier.padding(vertical = 10.dp)) {
                        Text(
                            text = device.name,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                        )
                        Text(
                            text = device.address,
                            color = AutoARMuted,
                            fontSize = 12.sp,
                        )
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val isActive = state.connectionStatus in setOf(
                ObdConnectionStatus.CONNECTING,
                ObdConnectionStatus.CONNECTED,
                ObdConnectionStatus.INITIALIZING,
                ObdConnectionStatus.READY,
            )
            Button(
                onClick = onConnect,
                enabled = state.permissionGranted &&
                    state.selectedAddress != null &&
                    state.bluetoothAvailability == BluetoothAvailability.ENABLED &&
                    !isActive,
                colors = ButtonDefaults.buttonColors(
                    containerColor = AutoARAccent,
                    contentColor = AutoARBackground,
                ),
                modifier = Modifier.weight(1f),
            ) {
                Text("Connect")
            }
            OutlinedButton(
                onClick = onDisconnect,
                enabled = isActive,
                modifier = Modifier.weight(1f),
            ) {
                Text("Disconnect")
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(
                color = when (state.connectionStatus) {
                    ObdConnectionStatus.READY -> AutoARAccent
                    ObdConnectionStatus.CONNECTING,
                    ObdConnectionStatus.CONNECTED,
                    ObdConnectionStatus.INITIALIZING -> Color(0xFFFFC857)
                    ObdConnectionStatus.DISCONNECTED,
                    ObdConnectionStatus.CONNECTION_ERROR -> Color(0xFFFF6B6B)
                }
            )
            Text(
                text = state.connectionStatus.displayName,
                color = Color.White,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
            )
        }
        state.message?.let {
            Text(text = it, color = AutoARMuted, fontSize = 13.sp)
        }
    }
}

@Composable
private fun DiagnosticConsole(
    state: ObdUiState,
    onSendTestCommand: () -> Unit,
) {
    SectionCard {
        Text(
            text = "DIAGNOSTIC COMMUNICATION",
            color = AutoARAccent,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
        )
        Text(
            text = "Send the standard Mode 01 PID support query (0100).",
            color = AutoARMuted,
            fontSize = 13.sp,
        )
        Button(
            onClick = onSendTestCommand,
            enabled = state.connectionStatus == ObdConnectionStatus.READY &&
                !state.isSendingCommand,
            colors = ButtonDefaults.buttonColors(
                containerColor = AutoARAccent,
                contentColor = AutoARBackground,
            ),
        ) {
            Text(if (state.isSendingCommand) "Waiting for adapter…" else "Send 0100")
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = Color(0xFF0B1218),
        ) {
            Text(
                text = state.console.ifEmpty { "No commands sent yet." },
                modifier = Modifier.padding(14.dp),
                color = if (state.console.isEmpty()) AutoARMuted else Color(0xFFC9F7E5),
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun SectionCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = AutoARCard),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content,
        )
    }
}

@Composable
private fun StatusDot(color: Color) {
    Surface(
        modifier = Modifier
            .padding(end = 9.dp)
            .size(9.dp),
        color = color,
        shape = CircleShape,
    ) {}
}

private val ObdConnectionStatus.displayName: String
    get() = when (this) {
        ObdConnectionStatus.DISCONNECTED -> "Disconnected"
        ObdConnectionStatus.CONNECTING -> "Connecting"
        ObdConnectionStatus.CONNECTED -> "Connected"
        ObdConnectionStatus.INITIALIZING -> "Initialising adapter"
        ObdConnectionStatus.READY -> "Ready"
        ObdConnectionStatus.CONNECTION_ERROR -> "Connection error"
    }
