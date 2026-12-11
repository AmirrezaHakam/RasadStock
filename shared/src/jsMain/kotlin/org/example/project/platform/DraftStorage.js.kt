package org.example.project.platform

import kotlinx.browser.window

actual fun platformDraftStorage(): DraftStorage = object : DraftStorage {
    override fun read(key: String) = window.localStorage.getItem(key)
    override fun write(key: String, value: String?) {
        if (value == null) window.localStorage.removeItem(key)
        else window.localStorage.setItem(key, value)
    }
}
