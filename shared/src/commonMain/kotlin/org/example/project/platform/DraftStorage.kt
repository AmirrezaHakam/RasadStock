package org.example.project.platform

import kotlinx.serialization.json.Json
import org.example.project.domain.model.ActiveShiftContext
import org.example.project.domain.model.ShiftDraft

interface DraftStorage {
    fun read(key: String): String?
    fun write(key: String, value: String?)
}

expect fun platformDraftStorage(): DraftStorage

class ShiftRecords(private val storage: DraftStorage, private val userId: String, private val branchId: String) {
    private val prefix = "rasad.shift.v1.$userId.$branchId"

    companion object {
        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

        fun lastContext(storage: DraftStorage, userId: String): ActiveShiftContext? =
            runCatching {
                storage.read("rasad.shift.v1.$userId.context")?.let { json.decodeFromString<ActiveShiftContext>(it) }
            }.getOrNull()
    }

    fun context() = lastContext(storage, userId)?.takeIf { it.branchId == branchId }
    fun draft() = storage.read("$prefix.draft")?.let { json.decodeFromString<ShiftDraft>(it) }
    fun confirm(context: ActiveShiftContext) = storage.write("rasad.shift.v1.$userId.context", json.encodeToString(context))
    fun save(draft: ShiftDraft) = storage.write("$prefix.draft", json.encodeToString(draft))
    fun clearDraft() = storage.write("$prefix.draft", null)
}
