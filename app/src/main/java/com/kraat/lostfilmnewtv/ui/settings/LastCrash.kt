package com.kraat.lostfilmnewtv.ui.settings

import com.kraat.lostfilmnewtv.BuildConfig
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant

internal class LastCrash(private val directory: File) {
    private val file = directory.resolve("last-crash.txt")

    @Synchronized
    fun save(error: Throwable) {
        val temp = directory.resolve("last-crash.tmp")
        temp.bufferedWriter().use { writer ->
            val version = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
            writer.appendLine("${Instant.now()} • $version")
            var remaining = MAX_CRASH_CHARS
            for (line in traceLines(error).take(MAX_CRASH_LINES)) {
                val safe = DiagnosticsReport.redact(line).take(remaining)
                writer.appendLine(safe)
                remaining -= safe.length
                if (remaining == 0) break
            }
        }
        Files.move(
            temp.toPath(),
            file.toPath(),
            StandardCopyOption.ATOMIC_MOVE,
            StandardCopyOption.REPLACE_EXISTING,
        )
    }

    private fun traceLines(error: Throwable): Sequence<String> = sequence {
        for (cause in generateSequence(error) { it.cause }.take(MAX_CAUSES)) {
            val prefix = if (cause === error) "" else "Caused by: "
            val message = cause.message.orEmpty()
            val detail = if (message.length > MAX_MESSAGE || '\n' in message || '\r' in message) {
                "[redacted]"
            } else {
                message
            }
            yield("$prefix${cause.javaClass.name}: $detail")
            val frames = cause.stackTrace
            for (frame in frames.take(MAX_FRAMES)) yield("    at $frame")
            if (frames.size > MAX_FRAMES) yield("    …[truncated]")
        }
    }

    fun read(): List<String> = runCatching {
        file.useLines { lines -> lines.take(MAX_CRASH_LINES + 1).toList() }
    }.getOrDefault(emptyList())

    companion object {
        private const val MAX_CRASH_CHARS = 30_000
        private const val MAX_CRASH_LINES = 200
        private const val MAX_CAUSES = 8
        private const val MAX_FRAMES = 32
        private const val MAX_MESSAGE = 1024
        private var store: LastCrash? = null

        fun previous(): List<String> = store?.read().orEmpty()

        fun install(directory: File) {
            val previous = Thread.getDefaultUncaughtExceptionHandler() ?: return
            val crash = LastCrash(directory)
            store = crash
            Thread.setDefaultUncaughtExceptionHandler { thread, error ->
                try {
                    runCatching { crash.save(error) }
                } finally {
                    previous.uncaughtException(thread, error)
                }
            }
        }
    }
}
