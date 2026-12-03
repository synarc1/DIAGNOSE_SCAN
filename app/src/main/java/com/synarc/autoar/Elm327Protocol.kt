package com.synarc.autoar

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.util.Locale
enum class Elm327ResponseStatus {
    RESPONSE,
    NO_DATA,
    ERROR,
    UNABLE_TO_CONNECT,
    UNSUPPORTED,
}

data class Elm327Response(
    val command: String,
    val raw: String,
    val status: Elm327ResponseStatus,
)

class Elm327Protocol(private val connection: ObdConnection) {
    private val commandMutex = Mutex()

    suspend fun initialize() {
        val initializationCommands = listOf(
            "ATZ" to 10_000L,
            "ATE0" to 4_000L,
            "ATL0" to 4_000L,
            "ATS0" to 4_000L,
            "ATH0" to 4_000L,
            "ATSP0" to 6_000L,
        )

        for ((command, timeout) in initializationCommands) {
            val response = sendCommand(command, timeout)
            if (response.status != Elm327ResponseStatus.RESPONSE) {
                throw IOException(
                    "Adapter did not accept $command (${response.status.displayName})."
                )
            }
        }
    }

    suspend fun sendCommand(command: String, timeoutMillis: Long = DEFAULT_TIMEOUT_MILLIS): Elm327Response =
        commandMutex.withLock {
            val normalizedCommand = command.trim()
            require(normalizedCommand.isNotEmpty()) { "Command cannot be empty." }
            require('\r' !in normalizedCommand && '\n' !in normalizedCommand) {
                "A command must contain a single line."
            }
            require(timeoutMillis > 0) { "Timeout must be greater than zero." }

            withContext(Dispatchers.IO) {
                connection.output.write(
                    (normalizedCommand + "\r").toByteArray(StandardCharsets.US_ASCII)
                )
                connection.output.flush()
            }

            val rawResponse = readUntilPrompt(timeoutMillis)
            Elm327Response(
                command = normalizedCommand,
                raw = rawResponse,
                status = classify(rawResponse),
            )
        }

    private suspend fun readUntilPrompt(timeoutMillis: Long): String {
        val response = ByteArrayOutputStream()
        val buffer = ByteArray(256)
        val deadline = SystemClock.elapsedRealtime() + timeoutMillis
        var promptReceived = false

        while (!promptReceived && SystemClock.elapsedRealtime() < deadline) {
            val available = withContext(Dispatchers.IO) { connection.input.available() }
            if (available == 0) {
                delay(20)
                continue
            }

            val count = withContext(Dispatchers.IO) {
                connection.input.read(buffer, 0, minOf(buffer.size, available))
            }
            if (count < 0) {
                throw IOException("The adapter disconnected before completing its response.")
            }
            for (index in 0 until count) {
                if (buffer[index] == PROMPT) {
                    promptReceived = true
                    break
                }
                response.write(buffer[index].toInt())
                if (response.size() > MAX_RESPONSE_BYTES) {
                    throw IOException("The adapter response exceeded the supported size.")
                }
            }
        }

        if (!promptReceived) {
            val partialResponse = response.toString(StandardCharsets.US_ASCII.name()).trim()
            val detail = if (partialResponse.isEmpty()) {
                "No response was received."
            } else {
                "The response was incomplete: $partialResponse"
            }
            throw IOException("Timed out waiting for the adapter prompt. $detail")
        }

        val raw = response.toString(StandardCharsets.US_ASCII.name()).trim()
        if (raw.isEmpty()) {
            throw IOException("The adapter returned an empty response.")
        }
        return raw
    }

    private fun classify(raw: String): Elm327ResponseStatus {
        val normalized = raw.uppercase(Locale.ROOT)
        return when {
            "UNABLE TO CONNECT" in normalized -> Elm327ResponseStatus.UNABLE_TO_CONNECT
            "NO DATA" in normalized -> Elm327ResponseStatus.NO_DATA
            "ERROR" in normalized -> Elm327ResponseStatus.ERROR
            "?" in normalized -> Elm327ResponseStatus.UNSUPPORTED
            else -> Elm327ResponseStatus.RESPONSE
        }
    }

    private companion object {
        const val PROMPT: Byte = '>'.code.toByte()
        const val MAX_RESPONSE_BYTES = 8 * 1024
        const val DEFAULT_TIMEOUT_MILLIS = 5_000L
    }
}

private val Elm327ResponseStatus.displayName: String
    get() = when (this) {
        Elm327ResponseStatus.RESPONSE -> "response"
        Elm327ResponseStatus.NO_DATA -> "NO DATA"
        Elm327ResponseStatus.ERROR -> "ERROR"
        Elm327ResponseStatus.UNABLE_TO_CONNECT -> "UNABLE TO CONNECT"
        Elm327ResponseStatus.UNSUPPORTED -> "unsupported command"
    }
