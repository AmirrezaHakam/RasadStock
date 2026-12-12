package org.example.project.platform

import kotlinx.browser.document
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.set
import org.w3c.dom.HTMLAnchorElement
import org.w3c.dom.url.URL
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag

@OptIn(ExperimentalWasmJsInterop::class)
private fun bytesToJsArray(bytes: ByteArray): JsArray<JsAny?> {
    val array = JsArray<JsAny?>()
    val uint8 = Uint8Array(bytes.size)
    for (i in bytes.indices) {
        uint8[i] = bytes[i]
    }
    array[0] = uint8
    return array
}

actual val csvExportSuccessMessage: String = "دانلود فایل CSV آغاز شد."

@OptIn(ExperimentalWasmJsInterop::class)
actual suspend fun exportCsvFile(fileName: String, csvContent: String): Boolean {
    return runCatching {
        val bytes = encodeUtf8Bytes(csvContent)
        val blob = Blob(bytesToJsArray(bytes), BlobPropertyBag(type = "text/csv;charset=utf-8"))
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
        val codePoint = codePointAt(text, i)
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

private fun codePointAt(text: String, index: Int): Int {
    val high = text[index]
    if (high.isHighSurrogate() && index + 1 < text.length) {
        val low = text[index + 1]
        if (low.isLowSurrogate()) {
            return ((high.code - 0xD800) shl 10) + (low.code - 0xDC00) + 0x10000
        }
    }
    return high.code
}
