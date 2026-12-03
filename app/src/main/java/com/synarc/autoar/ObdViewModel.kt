package com.synarc.autoar

import android.app.Application
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.yield
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

enum class ObdConnectionStatus {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    INITIALIZING,
    READY,
    CONNECTION_ERROR,
}

data class ObdUiState(
    val permissionGranted: Boolean = false,
    val bluetoothAvailability: BluetoothAvailability? = null,
    val devices: List<PairedBluetoothDevice> = emptyList(),
    val selectedAddress: String? = null,
    val connectionStatus: ObdConnectionStatus = ObdConnectionStatus.DISCONNECTED,
    val message: String? = null,
    val console: String = "",
    val isSendingCommand: Boolean = false,
    val isRefreshing: Boolean = false,
)

class ObdViewModel(application: Application) : AndroidViewModel(application) {
    private val bluetoothManager = ObdBluetoothManager(application)
    private val _uiState = MutableStateFlow(ObdUiState())
    val uiState: StateFlow<ObdUiState> = _uiState.asStateFlow()

    private var activeConnection: ObdConnection? = null
    private var protocol: Elm327Protocol? = null
    private var connectionJob: Job? = null
    private var commandJob: Job? = null
    private var selectedDeviceAddress: String? = null

    private val disconnectReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != BluetoothDevice.ACTION_ACL_DISCONNECTED) return
            val disconnectedDevice = intent.bluetoothDeviceExtra() ?: return
            val disconnectedAddress = try {
                disconnectedDevice.address
            } catch (error: SecurityException) {
                _uiState.value = _uiState.value.copy(
                    permissionGranted = false,
                    message = "Bluetooth permission was revoked.",
                )
                return
            }
            if (disconnectedAddress == selectedDeviceAddress) {
                handleUnexpectedDisconnect()
            }
        }
    }

    init {
        val filter = IntentFilter(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        ContextCompat.registerReceiver(
            application,
            disconnectReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    fun onBluetoothPermissionResult(granted: Boolean) {
        _uiState.value = _uiState.value.copy(
            permissionGranted = granted,
            message = if (granted) null else "Bluetooth permission is required to view and connect to paired devices.",
        )
        if (granted) refreshDevices()
    }

    fun selectDevice(address: String) {
        _uiState.value = _uiState.value.copy(selectedAddress = address, message = null)
    }

    fun refreshDevices() {
        if (!_uiState.value.permissionGranted) return
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isRefreshing = true, message = null)
            try {
                val availability = withContext(Dispatchers.IO) { bluetoothManager.availability() }
                val devices = if (availability == BluetoothAvailability.ENABLED) {
                    withContext(Dispatchers.IO) { bluetoothManager.pairedDevices() }
                } else {
                    emptyList()
                }
                val selectedAddress = _uiState.value.selectedAddress
                    ?.takeIf { selected -> devices.any { it.address == selected } }
                    ?: devices.firstOrNull()?.address
                _uiState.value = _uiState.value.copy(
                    bluetoothAvailability = availability,
                    devices = devices,
                    selectedAddress = selectedAddress,
                    isRefreshing = false,
                    message = when (availability) {
                        BluetoothAvailability.UNAVAILABLE -> "This device does not have a Bluetooth adapter."
                        BluetoothAvailability.DISABLED -> "Bluetooth is turned off."
                        BluetoothAvailability.ENABLED -> null
                    },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: SecurityException) {
                _uiState.value = _uiState.value.copy(
                    permissionGranted = false,
                    isRefreshing = false,
                    message = "Bluetooth permission was denied. Grant permission to continue.",
                )
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    isRefreshing = false,
                    message = "Could not read paired Bluetooth devices: ${error.message ?: "unknown error"}",
                )
            }
        }
    }

    fun connectSelectedDevice() {
        val address = _uiState.value.selectedAddress ?: run {
            _uiState.value = _uiState.value.copy(message = "Select a paired device first.")
            return
        }
        if (!_uiState.value.permissionGranted) {
            _uiState.value = _uiState.value.copy(
                message = "Bluetooth permission is required to connect."
            )
            return
        }
        if (_uiState.value.bluetoothAvailability != BluetoothAvailability.ENABLED) {
            refreshDevices()
            return
        }

        connectionJob?.cancel()
        connectionJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                connectionStatus = ObdConnectionStatus.CONNECTING,
                message = "Connecting to the selected adapter…",
                console = "",
            )
            selectedDeviceAddress = address
            var newConnection: ObdConnection? = null
            try {
                newConnection = withContext(Dispatchers.IO) {
                    bluetoothManager.connect(address)
                }
                activeConnection = newConnection
                protocol = Elm327Protocol(newConnection)
                _uiState.value = _uiState.value.copy(
                    connectionStatus = ObdConnectionStatus.CONNECTED,
                    message = "Bluetooth connection established.",
                )
                yield()
                _uiState.value = _uiState.value.copy(
                    connectionStatus = ObdConnectionStatus.INITIALIZING,
                    message = "Connected. Initialising ELM327 adapter…",
                )
                protocol?.initialize()
                _uiState.value = _uiState.value.copy(
                    connectionStatus = ObdConnectionStatus.READY,
                    message = "Adapter initialised and ready.",
                )
            } catch (cancelled: CancellationException) {
                withContext(NonCancellable + Dispatchers.IO) {
                    closeAfterFailure(newConnection)
                }
                if (activeConnection === newConnection) {
                    activeConnection = null
                    protocol = null
                }
                throw cancelled
            } catch (error: Exception) {
                closeAfterFailure(newConnection)
                activeConnection = null
                protocol = null
                _uiState.value = _uiState.value.copy(
                    connectionStatus = ObdConnectionStatus.CONNECTION_ERROR,
                    message = "Connection error: ${error.message ?: "Unable to connect to the adapter."}",
                )
            }
        }
    }

    fun disconnect() {
        connectionJob?.cancel()
        connectionJob = null
        commandJob?.cancel()
        commandJob = null
        val connection = activeConnection
        activeConnection = null
        protocol = null
        selectedDeviceAddress = null
        _uiState.value = _uiState.value.copy(
            connectionStatus = ObdConnectionStatus.DISCONNECTED,
            message = "Disconnected.",
            isSendingCommand = false,
        )
        viewModelScope.launch(Dispatchers.IO) {
            try {
                connection?.close()
            } catch (error: IOException) {
                Log.w(TAG, "Failed to close the Bluetooth connection", error)
                _uiState.value = _uiState.value.copy(
                    connectionStatus = ObdConnectionStatus.CONNECTION_ERROR,
                    message = error.message,
                )
            }
        }
    }

    fun sendTestCommand() {
        val activeProtocol = protocol ?: return
        if (_uiState.value.connectionStatus != ObdConnectionStatus.READY ||
            _uiState.value.isSendingCommand
        ) return

        commandJob = viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isSendingCommand = true, message = null)
            try {
                val response = activeProtocol.sendCommand("0100")
                _uiState.value = _uiState.value.copy(
                    console = "> ${response.command}\n${response.raw.replace("\r\n", "\n").replace('\r', '\n')}",
                    isSendingCommand = false,
                    message = response.status.takeIf { it != Elm327ResponseStatus.RESPONSE }
                        ?.let { "Adapter response: ${it.displayMessage}" },
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                val connection = activeConnection
                activeConnection = null
                protocol = null
                _uiState.value = _uiState.value.copy(
                    connectionStatus = ObdConnectionStatus.CONNECTION_ERROR,
                    isSendingCommand = false,
                    message = "Command failed: ${error.message ?: "No complete adapter response."}",
                )
                viewModelScope.launch(Dispatchers.IO) { closeAfterFailure(connection) }
            } finally {
                commandJob = null
            }
        }
    }

    private fun handleUnexpectedDisconnect() {
        connectionJob?.cancel()
        connectionJob = null
        commandJob?.cancel()
        commandJob = null
        val connection = activeConnection
        activeConnection = null
        protocol = null
        selectedDeviceAddress = null
        _uiState.value = _uiState.value.copy(
            connectionStatus = ObdConnectionStatus.CONNECTION_ERROR,
            isSendingCommand = false,
            message = "The Bluetooth adapter disconnected unexpectedly.",
        )
        viewModelScope.launch(Dispatchers.IO) { closeAfterFailure(connection) }
    }

    private suspend fun closeAfterFailure(connection: ObdConnection?) {
        try {
            connection?.close()
        } catch (error: IOException) {
            Log.w(TAG, "Failed to close the Bluetooth connection after an error", error)
        }
    }

    override fun onCleared() {
        getApplication<Application>().unregisterReceiver(disconnectReceiver)
        val connection = activeConnection
        activeConnection = null
        if (connection != null) {
            Dispatchers.IO.dispatch(kotlin.coroutines.EmptyCoroutineContext) {
                try {
                    connection.close()
                } catch (error: IOException) {
                    Log.w(TAG, "Failed to close the Bluetooth connection when the screen was cleared", error)
                }
            }
        }
        super.onCleared()
    }

    private companion object {
        const val TAG = "AutoAR.ObdViewModel"
    }
}

@Suppress("DEPRECATION")
private fun Intent.bluetoothDeviceExtra(): BluetoothDevice? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
    } else {
        getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
    }

private val Elm327ResponseStatus.displayMessage: String
    get() = when (this) {
        Elm327ResponseStatus.RESPONSE -> "response"
        Elm327ResponseStatus.NO_DATA -> "NO DATA"
        Elm327ResponseStatus.ERROR -> "ERROR"
        Elm327ResponseStatus.UNABLE_TO_CONNECT -> "UNABLE TO CONNECT"
        Elm327ResponseStatus.UNSUPPORTED -> "unsupported command"
    }
