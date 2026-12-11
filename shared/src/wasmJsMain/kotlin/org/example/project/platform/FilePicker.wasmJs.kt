package org.example.project.platform

import kotlinx.browser.document
import org.w3c.dom.HTMLInputElement
import org.w3c.files.FileReader

@OptIn(ExperimentalWasmJsInterop::class)
actual fun pickTextFile(onPicked: (String?) -> Unit): Boolean {
    return runCatching {
        val input = (document.createElement("input") as HTMLInputElement).apply {
            type = "file"
            accept = ".csv,.tsv,.txt,text/csv,text/tab-separated-values,text/plain"
            style.display = "none"
        }
        document.body?.appendChild(input)
        input.onchange = {
            val file = input.files?.item(0)
            document.body?.removeChild(input)
            if (file == null) {
                onPicked(null)
            } else {
                val reader = FileReader()
                reader.onload = {
                    val result = reader.result
                    onPicked(if (result == null) "" else result.toString())
                }
                reader.onerror = { onPicked(null) }
                reader.readAsText(file)
            }
        }
        input.click()
        true
    }.getOrDefault(false)
}
