package org.example.project.platform

import android.content.Context
import android.content.Intent

object AndroidContextHolder {
    var appContext: Context? = null
    var textFilePicker: (() -> Unit)? = null
    var onTextFilePicked: ((String?) -> Unit)? = null
}

actual fun exportCsvFile(fileName: String, csvContent: String): Boolean {
    val context = AndroidContextHolder.appContext ?: return false
    return runCatching {
        val safeName = if (fileName.endsWith(".csv")) fileName else "$fileName.csv"
        val exportsDir = java.io.File(context.cacheDir, "exports").apply { mkdirs() }
        java.io.File(exportsDir, safeName).writeText(csvContent)

        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, safeName)
            putExtra(Intent.EXTRA_TEXT, csvContent)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(shareIntent, safeName).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        true
    }.getOrDefault(false)
}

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
