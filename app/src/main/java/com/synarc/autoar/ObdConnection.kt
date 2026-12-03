package com.synarc.autoar

import android.bluetooth.BluetoothSocket
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

class ObdConnection internal constructor(
    private val socket: BluetoothSocket,
) : Closeable {
    val input: InputStream
        get() = socket.inputStream

    val output: OutputStream
        get() = socket.outputStream

    override fun close() {
        try {
            socket.close()
        } catch (error: IOException) {
            throw IOException("Failed to close the Bluetooth connection.", error)
        }
    }
}
