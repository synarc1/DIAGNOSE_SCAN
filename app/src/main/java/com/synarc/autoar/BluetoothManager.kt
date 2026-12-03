package com.synarc.autoar

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager as AndroidBluetoothManager
import android.content.pm.PackageManager
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import java.io.IOException
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class PairedBluetoothDevice(
    val name: String,
    val address: String,
)

enum class BluetoothAvailability {
    ENABLED,
    DISABLED,
    UNAVAILABLE,
}

class ObdBluetoothManager(context: Context) {
    private val appContext = context.applicationContext
    private val adapter =
        (appContext.getSystemService(Context.BLUETOOTH_SERVICE)
            as? AndroidBluetoothManager)?.adapter

    @SuppressLint("MissingPermission")
    fun availability(): BluetoothAvailability {
        requireConnectPermission()
        val bluetoothAdapter = adapter ?: return BluetoothAvailability.UNAVAILABLE
        return if (bluetoothAdapter.isEnabled) {
            BluetoothAvailability.ENABLED
        } else {
            BluetoothAvailability.DISABLED
        }
    }

    @SuppressLint("MissingPermission")
    fun pairedDevices(): List<PairedBluetoothDevice> {
        requireConnectPermission()
        val bluetoothAdapter = adapter ?: return emptyList()
        return bluetoothAdapter.bondedDevices
            .map { device ->
                PairedBluetoothDevice(
                    name = device.name?.takeIf(String::isNotBlank) ?: "Unknown device",
                    address = device.address,
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    @SuppressLint("MissingPermission")
    suspend fun connect(address: String, timeoutMillis: Long = 15_000): ObdConnection {
        requireConnectPermission()
        val bluetoothAdapter = adapter
            ?: throw IOException("Bluetooth is not available on this device.")
        val device = bluetoothAdapter.bondedDevices
            .firstOrNull { it.address == address }
            ?: throw IOException("The selected device is no longer paired.")
        val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)

        try {
            try {
                withTimeout(timeoutMillis) {
                    connectSocket(socket)
                }
            } catch (timeout: TimeoutCancellationException) {
                throw IOException("Connection timed out. Check that the adapter is powered on and nearby.", timeout)
            }
            return ObdConnection(socket)
        } catch (error: Exception) {
            try {
                socket.close()
            } catch (closeError: IOException) {
                error.addSuppressed(closeError)
                Log.w(TAG, "Failed to close an unsuccessful Bluetooth connection", closeError)
            }
            throw error
        }
    }

    private suspend fun connectSocket(socket: android.bluetooth.BluetoothSocket) {
        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation {
                try {
                    socket.close()
                } catch (closeError: IOException) {
                    Log.w(TAG, "Failed to close a cancelled Bluetooth connection", closeError)
                }
            }
            Dispatchers.IO.dispatch(continuation.context) {
                try {
                    socket.connect()
                    resumeIfActive(continuation)
                } catch (error: Exception) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(error)
                    }
                }
            }
        }
    }

    private fun resumeIfActive(continuation: CancellableContinuation<Unit>) {
        if (continuation.isActive) {
            continuation.resume(Unit)
        }
    }

    private fun requireConnectPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.BLUETOOTH_CONNECT,
            ) != PackageManager.PERMISSION_GRANTED
        ) {
            throw SecurityException("Bluetooth permission is required for paired-device access.")
        }
    }

    private companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
        const val TAG = "AutoAR.Bluetooth"
    }
}
