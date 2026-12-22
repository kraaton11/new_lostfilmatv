package com.kraat.lostfilmnewtv.data.settings

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import java.io.File
import java.io.IOException

internal fun saveDiagnostics(context: Context, report: String): String {
    val name = "lostfilm-diagnostics-${System.currentTimeMillis()}.txt"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        writeDownload(context, name, report)
        return "${Environment.DIRECTORY_DOWNLOADS}/$name"
    }
    return writeAppDownload(context, name, report)
}

internal fun writeAppDownload(context: Context, name: String, report: String): String {
    val directory = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        ?: throw IOException("Storage unavailable")
    val file = File(directory, name)
    try {
        file.writeText(report)
    } catch (failure: IOException) {
        file.delete()
        throw failure
    }
    return file.absolutePath
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun writeDownload(context: Context, name: String, report: String) {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, name)
        put(MediaStore.Downloads.MIME_TYPE, "text/plain")
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: throw IOException("Could not create download")
    var published = false
    try {
        writeReport(resolver, uri, report)
        values.clear()
        values.put(MediaStore.Downloads.IS_PENDING, 0)
        published = resolver.update(uri, values, null, null) == 1
        if (!published) throw IOException("Could not publish download")
    } finally {
        if (!published) resolver.delete(uri, null, null)
    }
}

private fun writeReport(resolver: ContentResolver, uri: Uri, report: String) {
    val stream = resolver.openOutputStream(uri) ?: throw IOException("Could not open download")
    stream.use { it.write(report.encodeToByteArray()) }
}
