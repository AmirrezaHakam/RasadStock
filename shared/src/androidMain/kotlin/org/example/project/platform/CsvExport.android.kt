package org.example.project.platform

import android.content.Intent
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val CSV_MIME_TYPE = "text/csv"

object AndroidContextHolder {
    var appContext: Context? = null
    var textFilePicker: (() -> Unit)? = null
    var onTextFilePicked: ((String?) -> Unit)? = null
}

actual val csvExportSuccessMessage: String
    get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        "فایل CSV در پوشه Downloads ذخیره شد."
    } else {
        "فایل CSV برای باز کردن آماده شد."
    }

actual suspend fun exportCsvFile(fileName: String, csvContent: String): Boolean {
    val context = AndroidContextHolder.appContext ?: return false
    val baseName = fileName.substringAfterLast('/').substringAfterLast('\\').ifBlank { "export.csv" }
    val safeName = if (baseName.endsWith(".csv", ignoreCase = true)) baseName else "$baseName.csv"
    val bytes = (if (csvContent.startsWith('\uFEFF')) csvContent else "\uFEFF$csvContent").encodeToByteArray()

    val uri = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            saveToDownloads(context, safeName, bytes)
        } else {
            saveToCache(context, safeName, bytes)
        }
    } ?: return false

    withContext(Dispatchers.Main.immediate) {
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, CSV_MIME_TYPE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(viewIntent, "باز کردن فایل با...").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        // A missing CSV viewer does not change the save result.
        runCatching { context.startActivity(chooser) }
    }
    return true
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun saveToDownloads(context: Context, fileName: String, bytes: ByteArray): Uri? {
    val resolver = context.contentResolver
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, fileName)
        put(MediaStore.Downloads.MIME_TYPE, CSV_MIME_TYPE)
        put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val uri = runCatching { resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) }.getOrNull()
        ?: return null

    return runCatching {
        requireNotNull(resolver.openOutputStream(uri)).use { it.write(bytes) }
        val published = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
        check(resolver.update(uri, published, null, null) == 1)
        uri
    }.onFailure {
        runCatching { resolver.delete(uri, null, null) }
    }.getOrNull()
}

private fun saveToCache(context: Context, fileName: String, bytes: ByteArray): Uri? = runCatching {
    val directory = File(context.cacheDir, "exports").apply { mkdirs() }
    val cacheFile = File(directory, fileName)
    cacheFile.writeBytes(bytes)
    FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", cacheFile)
}.getOrNull()

actual fun pickTextFile(onPicked: (String?) -> Unit): Boolean {
    val launcher = AndroidContextHolder.textFilePicker ?: return false
    AndroidContextHolder.onTextFilePicked = onPicked
    return runCatching {
        launcher()
        true
    }.getOrElse {
        AndroidContextHolder.onTextFilePicked = null
        false
    }
}
