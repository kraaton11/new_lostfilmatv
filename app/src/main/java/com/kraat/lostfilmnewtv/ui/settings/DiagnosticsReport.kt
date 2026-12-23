package com.kraat.lostfilmnewtv.ui.settings

import android.util.Log
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.URI
import java.net.URISyntaxException

/**
 * Сборка диагностического отчёта для экрана «Отправить диагностику».
 *
 * Отчёт намеренно не содержит секретов: в него не передаются сессия, куки,
 * токены и пароли — только версия приложения, активное зеркало LostFilm,
 * адрес и этапы запуска TorrServe без учётных данных, версия Android и последние строки лога
 * самого процесса.
 */
private const val DIAGNOSTICS_TAG = "DiagnosticsReport"

internal object DiagnosticsReport {

    const val MAX_LOG_LINES = 1_000
    const val MAX_CONTENT_LENGTH = 500_000
    private const val TRUNCATED = "…[truncated]"

    data class Input(
        val appVersionName: String,
        val appVersionCode: Int,
        val lostFilmMirror: String,
        val torrServeBaseUrl: String,
        val androidRelease: String,
        val androidSdkInt: Int,
        val deviceManufacturer: String,
        val deviceModel: String,
        val logLines: List<String>,
        val crashLines: List<String> = emptyList(),
        val torrServeLines: List<String> = emptyList(),
    )

    fun build(input: Input): String {
        val sb = StringBuilder()
        sb.appendLine("LostFilm New TV — diagnostics")
        sb.appendLine("App version: ${input.appVersionName} (${input.appVersionCode})")
        sb.appendLine("Android: ${input.androidRelease} (API ${input.androidSdkInt})")
        sb.appendLine("Device: ${input.deviceManufacturer} ${input.deviceModel}")
        sb.appendLine("LostFilm mirror: ${input.lostFilmMirror}")
        sb.appendLine("TorrServe address: ${sanitizeTorrServeAddress(input.torrServeBaseUrl)}")
        sb.appendLine()
        input.torrServeLines.forEach { sb.appendLine(redact(it)) }
        if (input.crashLines.isNotEmpty()) {
            sb.appendLine("--- Last uncaught exception ---")
            input.crashLines.forEach { sb.appendLine(redact(it)) }
        }
        // Keep the diagnostic sections and the newest complete log lines.
        val log = ArrayDeque<String>()
        var remaining = MAX_CONTENT_LENGTH - sb.length - logHeader(MAX_LOG_LINES).length -
            TRUNCATED.length - 1
        for (line in input.logLines.asReversed().take(MAX_LOG_LINES)) {
            val safe = redact(line)
            if (safe.length + 1 > remaining) break
            log.addFirst(safe)
            remaining -= safe.length + 1
        }
        sb.appendLine(logHeader(log.size))
        log.forEach { sb.appendLine(it) }
        if (log.size < input.logLines.size) sb.append(TRUNCATED)
        return sb.toString().take(MAX_CONTENT_LENGTH)
    }

    private fun logHeader(count: Int) = "--- Log (last $count lines) ---"

    fun redact(line: String): String =
        if (sensitiveLog.containsMatchIn(line)) "[redacted]" else line

    private val sensitiveLog = Regex(
        """(?i)@|authorization|cookie|password|passwd|token|session|api[_-]?key|secret|""" +
            """magnet:|/api/stream/|https?://\S+\?""",
    )

    /** Оставляет только схему, хост и порт: логин, пароль и путь отрезаются. */
    @Suppress("ReturnCount")
    fun sanitizeTorrServeAddress(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return "(not configured)"
        val uri = try {
            URI(trimmed)
        } catch (_: URISyntaxException) {
            return "(invalid address)"
        }
        val host = uri.host ?: return "(invalid address)"
        val scheme = uri.scheme?.takeIf { it.isNotBlank() } ?: "http"
        val portPart = if (uri.port > 0) ":${uri.port}" else ""
        return "$scheme://$host$portPart"
    }
}

/** Источник строк лога; на устройстве — дамп logcat текущего процесса. */
internal fun interface DiagnosticsLogSource {
    fun readLastLines(maxLines: Int): List<String>
}

internal object LogcatDiagnosticsLogSource : DiagnosticsLogSource {
    override fun readLastLines(maxLines: Int): List<String> {
        val pid = android.os.Process.myPid()
        return try {
            val process = ProcessBuilder(
                "logcat",
                "-d",
                "--pid=$pid",
                "-t",
                maxLines.toString(),
            ).redirectErrorStream(true).start()
            val lines = BufferedReader(InputStreamReader(process.inputStream)).useLines { seq ->
                val recent = ArrayDeque<String>()
                seq.forEach { line ->
                    recent.addLast(line)
                    if (recent.size > maxLines) recent.removeFirst()
                }
                recent
            }
            process.waitFor()
            lines
        } catch (failure: IOException) {
            Log.w(DIAGNOSTICS_TAG, "Could not read logcat for diagnostics", failure)
            emptyList()
        } catch (failure: InterruptedException) {
            Thread.currentThread().interrupt()
            Log.w(DIAGNOSTICS_TAG, "Interrupted while reading logcat for diagnostics", failure)
            emptyList()
        }
    }
}
