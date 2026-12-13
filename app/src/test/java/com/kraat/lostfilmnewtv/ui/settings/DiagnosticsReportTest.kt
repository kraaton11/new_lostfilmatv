package com.kraat.lostfilmnewtv.ui.settings

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticsReportTest {
    @Test
    fun lastCrashSurvivesRestartAndRedactsBeforeSaving() {
        val dir = java.nio.file.Files.createTempDirectory("crash").toFile()
        try {
            val store = LastCrash(dir)
            assertTrue(store.read().isEmpty())
            store.save(IllegalStateException("old crash"))
            store.save(IllegalArgumentException("token=hidden", IOException("network failed")))
            val saved = LastCrash(dir).read()
            assertTrue(saved.any { it.contains("network failed") })
            assertFalse(saved.any { it.contains("hidden") || it.contains("old crash") })
            val data = input().copy(crashLines = saved + "password=hidden")
            val report = DiagnosticsReport.build(data)
            assertTrue(report.contains("network failed"))
            assertFalse(report.contains("hidden"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun masksSensitiveLogLines() {
        val lines = listOf(
            "http://user:hidden@nas",
            "Authorization: Bearer hidden",
            "Cookie: id=hidden",
        )
        assertFalse(DiagnosticsReport.build(input(logLines = lines)).contains("hidden"))
    }

    private fun input(
        torrServeBaseUrl: String = "http://192.168.1.50:7542",
        logLines: List<String> = listOf("line one", "line two"),
    ) = DiagnosticsReport.Input(
        appVersionName = "1.2.3",
        appVersionCode = 42,
        lostFilmMirror = "https://www.lostfilm.today",
        torrServeBaseUrl = torrServeBaseUrl,
        androidRelease = "15",
        androidSdkInt = 35,
        deviceManufacturer = "Sony",
        deviceModel = "KD-55X90J",
        logLines = logLines,
    )

    @Test
    fun build_includesVersionMirrorDeviceAndLog() {
        val report = DiagnosticsReport.build(input())

        assertTrue(report.contains("App version: 1.2.3 (42)"))
        assertTrue(report.contains("Android: 15 (API 35)"))
        assertTrue(report.contains("Device: Sony KD-55X90J"))
        assertTrue(report.contains("LostFilm mirror: https://www.lostfilm.today"))
        assertTrue(report.contains("TorrServe address: http://192.168.1.50:7542"))
        assertTrue(report.contains("line one"))
        assertTrue(report.contains("line two"))
    }

    @Test
    fun build_stripsTorrServeCredentialsAndPath() {
        val report = DiagnosticsReport.build(
            input(torrServeBaseUrl = "http://user:secretpass@192.168.1.50:7542/api/v1"),
        )

        assertTrue(report.contains("TorrServe address: http://192.168.1.50:7542"))
        assertFalse(report.contains("secretpass"))
        assertFalse(report.contains("user"))
        assertFalse(report.contains("/api/v1"))
    }

    @Test
    fun sanitizeTorrServeAddress_blankIsNotConfigured() {
        assertEquals("(not configured)", DiagnosticsReport.sanitizeTorrServeAddress(" "))
        assertEquals("(not configured)", DiagnosticsReport.sanitizeTorrServeAddress(""))
    }

    @Test
    fun sanitizeTorrServeAddress_invalidIsMarked() {
        assertEquals(
            "(invalid address)",
            DiagnosticsReport.sanitizeTorrServeAddress("http://:bad"),
        )
    }

    @Test
    fun build_truncatesOversizedReport() {
        val hugeLog = List(5000) { "x".repeat(100) }
        val report = DiagnosticsReport.build(input(logLines = hugeLog))

        assertTrue(report.length <= DiagnosticsReport.MAX_CONTENT_LENGTH + 20)
        assertTrue(report.endsWith("…[truncated]"))
    }

    @Test
    fun build_emptyLogStillProducesHeader() {
        val report = DiagnosticsReport.build(input(logLines = emptyList()))

        assertTrue(report.contains("Log (last 0 lines)"))
        assertTrue(report.contains("App version: 1.2.3 (42)"))
    }
}
