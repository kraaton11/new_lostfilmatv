package com.kraat.lostfilmnewtv.data.settings

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.eq
import org.mockito.ArgumentMatchers.isNull
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DiagnosticsFileTest {
    private val context = mock(Context::class.java)
    private val resolver = mock(ContentResolver::class.java)
    private val uri = Uri.withAppendedPath(MediaStore.Downloads.EXTERNAL_CONTENT_URI, "1")

    @Test
    fun appDirectoryContainsReadableReport() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val file = File(writeAppDownload(app, "report.txt", "Отчёт"))
        try {
            assertEquals("Отчёт", file.readText())
        } finally {
            file.delete()
        }
    }

    @Test
    fun publishesReportAfterWriting() {
        val output = ByteArrayOutputStream()
        prepareDownload()
        `when`(resolver.openOutputStream(uri)).thenReturn(output)
        `when`(resolver.update(eq(uri), any(), isNull(), isNull())).thenAnswer {
            assertEquals("Отчёт", output.toString("UTF-8"))
            assertEquals(0, it.getArgument<ContentValues>(1).getAsInteger("is_pending"))
            1
        }
        val path = saveDiagnostics(context, "Отчёт")
        assertTrue(path.startsWith("Download/lostfilm-diagnostics-"))
        assertTrue(path.endsWith(".txt"))
    }

    @Test
    fun removesUnfinishedDownloadOnFailure() {
        prepareDownload()
        assertThrows(IOException::class.java) { saveDiagnostics(context, "report") }
        verify(resolver).delete(uri, null, null)
    }

    private fun prepareDownload() {
        `when`(context.contentResolver).thenReturn(resolver)
        `when`(resolver.insert(eq(MediaStore.Downloads.EXTERNAL_CONTENT_URI), any())).thenAnswer {
            assertEquals(1, it.getArgument<ContentValues>(1).getAsInteger("is_pending"))
            uri
        }
    }
}
