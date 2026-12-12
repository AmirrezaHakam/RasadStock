package org.example.project.domain.util

import kotlinx.datetime.LocalDate
import org.example.project.domain.model.ShiftList
import org.example.project.domain.model.ShiftSlot

data class MissedShift(
    val dateIso: String,
    val slot: ShiftSlot,
)

sealed interface ShiftFeedEntry {
    val key: String

    data class Shift(val list: ShiftList) : ShiftFeedEntry {
        override val key: String get() = "shift:${list.branchId}:${list.date}:${list.slot.name}"
    }

    data class MissingGap(
        val missedCount: Int,
        val fromDateIso: String,
        val fromSlot: ShiftSlot,
        val toDateIso: String,
        val toSlot: ShiftSlot,
        val missedShifts: List<MissedShift>,
    ) : ShiftFeedEntry {
        override val key: String get() = "gap:$fromDateIso:${fromSlot.name}:$toDateIso:${toSlot.name}"

        fun toPersianMessage(): String {
            if (missedCount == 1 && missedShifts.size == 1) {
                val single = missedShifts.first()
                return "لیست شیفت ${single.slot.shortPersianName()} تاریخ ${formatShiftDate(single.dateIso)} ثبت نشده است."
            }
            if (missedCount in 2..3 && missedShifts.isNotEmpty()) {
                return missedShifts.joinToString("\n") { missed ->
                    "لیست شیفت ${missed.slot.shortPersianName()} تاریخ ${formatShiftDate(missed.dateIso)} ثبت نشده است."
                }
            }
            return "${toPersianDigits(missedCount.toString())} شیفت بین ${formatShiftDate(fromDateIso)} تا ${formatShiftDate(toDateIso)} ثبت نشده است."
        }
    }
}

private fun ShiftSlot.shortPersianName(): String = when (this) {
    ShiftSlot.MORNING -> "صبح"
    ShiftSlot.NIGHT -> "شب"
}

internal fun shiftSlotIndex(dateIso: String, slot: ShiftSlot): Long {
    val epochDay = LocalDate.parse(dateIso).toEpochDays()
    return epochDay * 2L + if (slot == ShiftSlot.MORNING) 0L else 1L
}

private fun missedShiftAt(slotIndex: Long): MissedShift {
    val slotBit = ((slotIndex % 2L) + 2L) % 2L
    val epochDay = (slotIndex - slotBit) / 2L
    val date = LocalDate.fromEpochDays(epochDay)
    val slot = if (slotBit == 0L) ShiftSlot.MORNING else ShiftSlot.NIGHT
    return MissedShift(dateIso = date.toString(), slot = slot)
}

fun buildShiftFeedTimeline(lists: List<ShiftList>): List<ShiftFeedEntry> {
    if (lists.isEmpty()) return emptyList()

    val indexed = lists.mapNotNull { list ->
        val parsed = runCatching { shiftSlotIndex(list.date, list.slot) }.getOrNull()
        parsed?.let { it to list }
    }
    if (indexed.size != lists.size) {
        return lists.map { ShiftFeedEntry.Shift(it) }
    }

    val sorted = indexed.sortedWith(
        compareByDescending<Pair<Long, ShiftList>> { it.first }
            .thenByDescending { it.second.lastUpdated },
    )

    val result = ArrayList<ShiftFeedEntry>(sorted.size * 2)
    for (i in sorted.indices) {
        val (newerIdx, newerList) = sorted[i]
        result += ShiftFeedEntry.Shift(newerList)
        if (i + 1 < sorted.size) {
            val olderIdx = sorted[i + 1].first
            val diff = newerIdx - olderIdx
            if (diff > 1L) {
                val missedCountLong = diff - 1L
                val missedCount = missedCountLong.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                val oldestMissed = missedShiftAt(olderIdx + 1L)
                val newestMissed = missedShiftAt(newerIdx - 1L)
                val inlineList = if (missedCountLong <= 3L) {
                    (newerIdx - 1L downTo olderIdx + 1L).map(::missedShiftAt)
                } else {
                    emptyList()
                }
                result += ShiftFeedEntry.MissingGap(
                    missedCount = missedCount,
                    fromDateIso = oldestMissed.dateIso,
                    fromSlot = oldestMissed.slot,
                    toDateIso = newestMissed.dateIso,
                    toSlot = newestMissed.slot,
                    missedShifts = inlineList,
                )
            }
        }
    }
    return result
}
