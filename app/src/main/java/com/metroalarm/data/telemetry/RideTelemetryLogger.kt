package com.metroalarm.data.telemetry

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class TelemetryEntry(
    val timestampMs: Long,
    val kind: String,
    val message: String
)

/**
 * Записывает диагностическую телеметрию поездки (фазы движения, перепады давления,
 * срабатывания радио-якорей, отфильтрованные роутеры и срабатывания будильника)
 * в локальный JSONL-файл для последующего анализа и подстройки порогов.
 */
class RideTelemetryLogger(
    private val context: Context
) {
    private val json = Json { encodeDefaults = true }
    private val maxInMemory = 300
    private val buffer = ArrayDeque<TelemetryEntry>()
    private val _entries = MutableStateFlow<List<TelemetryEntry>>(emptyList())
    val entries: StateFlow<List<TelemetryEntry>> = _entries.asStateFlow()

    private var activeLogFile: File? = null

    fun startNewSession(routeLabel: String, isReplay: Boolean = false) {
        if (isReplay) {
            // При повторном воспроизведении не перезаписываем последний реальный лог.
            activeLogFile = null
        } else {
            val dir = File(context.filesDir, "telemetry").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            activeLogFile = File(dir, "ride_$stamp.jsonl")
        }
        synchronized(buffer) {
            buffer.clear()
            _entries.value = emptyList()
        }
        log("SESSION_START", routeLabel)
    }

    fun log(kind: String, message: String, timestampMs: Long = System.currentTimeMillis()) {
        val entry = TelemetryEntry(timestampMs, kind, message)
        synchronized(buffer) {
            if (buffer.size >= maxInMemory) buffer.removeFirst()
            buffer.addLast(entry)
            _entries.value = buffer.toList()
        }
        runCatching {
            activeLogFile?.appendText(json.encodeToString(entry) + "\n")
        }
    }

    fun listSavedLogs(): List<File> {
        val dir = File(context.filesDir, "telemetry")
        if (!dir.exists()) return emptyList()
        return dir.listFiles { f -> f.extension == "jsonl" && !f.name.startsWith("replay_") }
            ?.sortedByDescending { it.lastModified() }
            .orEmpty()
    }

    fun hasSavedLogs(): Boolean = listSavedLogs().isNotEmpty()

    fun readLatestLogText(maxLines: Int = 80): String {
        val latest = listSavedLogs().firstOrNull() ?: return ""
        return runCatching {
            latest.readLines().takeLast(maxLines).joinToString("\n")
        }.getOrDefault("")
    }

    fun clearAllLogs() {
        activeLogFile = null
        val dir = File(context.filesDir, "telemetry")
        if (dir.exists()) {
            dir.listFiles()?.forEach { it.delete() }
        }
        synchronized(buffer) {
            buffer.clear()
            _entries.value = emptyList()
        }
    }
}
