package org.example.project.platform

import android.content.Context

actual fun platformDraftStorage(): DraftStorage = object : DraftStorage {
    private val prefs by lazy {
        requireNotNull(AndroidContextHolder.appContext).getSharedPreferences("shift_workflow", Context.MODE_PRIVATE)
    }

    override fun read(key: String) = prefs.getString(key, null)
    override fun write(key: String, value: String?) {
        prefs.edit().putString(key, value).apply()
    }
}
