package org.example.project.platform

import kotlinx.browser.document
import org.khronos.webgl.Uint8Array
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.url.URL
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag

actual val csvExportSuccessMessage: String = "دانلود فایل CSV آغاز شد."

actual suspend fun exportCsvFile(fileName: String, csvContent: String): Boolean {
    return runCatching {
        val bytes = encodeUtf8Bytes(csvContent)
        val parts = arrayOf<Any?>(Uint8Array(bytes.toTypedArray()))
        val blob = Blob(parts, BlobPropertyBag(type = "text/csv;charset=utf-8"))
        val url = URL.createObjectURL(blob)
        val anchor = (document.createElement("a") as HTMLAnchorElement).apply {
            href = url
            download = if (fileName.endsWith(".csv")) fileName else "$fileName.csv"
            style.display = "none"
        }
        document.body?.appendChild(anchor)
        anchor.click()
        document.body?.removeChild(anchor)
        URL.revokeObjectURL(url)
        true
    }.getOrDefault(false)
}

private fun encodeUtf8Bytes(text: String): ByteArray {
    val out = ArrayList<Byte>(text.length)
    var i = 0
    while (i < text.length) {
        val codePoint = text.codePointAt(i)
        when {
            codePoint <= 0x7F -> out += codePoint.toByte()
            codePoint <= 0x7FF -> {
                out += (0xC0 or (codePoint shr 6)).toByte()
                out += (0x80 or (codePoint and 0x3F)).toByte()
            }
            codePoint <= 0xFFFF -> {
                out += (0xE0 or (codePoint shr 12)).toByte()
                out += (0x80 or ((codePoint shr 6) and 0x3F)).toByte()
                out += (0x80 or (codePoint and 0x3F)).toByte()
            }
            else -> {
                out += (0xF0 or (codePoint shr 18)).toByte()
                out += (0x80 or ((codePoint shr 12) and 0x3F)).toByte()
                out += (0x80 or ((codePoint shr 6) and 0x3F)).toByte()
                out += (0x80 or (codePoint and 0x3F)).toByte()
            }
        }
        i += if (codePoint >= 0x10000) 2 else 1
    }
    return out.toByteArray()
}

private fun String.codePointAt(index: Int): Int {
    val high = this[index]
    if (high.isHighSurrogate() && index + 1 < length) {
        val low = this[index + 1]
        if (low.isLowSurrogate()) {
            return ((high.code - 0xD800) shl 10) + (low.code - 0xDC00) + 0x10000
        }
    }
    return high.code
}
