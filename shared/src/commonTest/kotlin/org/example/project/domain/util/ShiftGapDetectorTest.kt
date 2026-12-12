package org.example.project.domain.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.example.project.domain.model.ShiftList
import org.example.project.domain.model.ShiftSlot

class ShiftGapDetectorTest {

    private fun shift(dateIso: String, slot: ShiftSlot, lastUpdated: String = "${dateIso}T12:00:00Z") = ShiftList(
        branchId = "branch-main",
        date = dateIso,
        slot = slot,
        supervisorName = "سرشیفت نمونه",
        lastUpdated = lastUpdated,
        submissions = 1,
        itemCount = 2,
        totalQuantity = 10.0,
    )

    @Test
    fun emptyAndSingleShiftProduceNoGaps() {
        assertTrue(buildShiftFeedTimeline(emptyList()).isEmpty())

        val single = buildShiftFeedTimeline(listOf(shift("2024-03-20", ShiftSlot.MORNING)))
        assertEquals(1, single.size)
        assertIs<ShiftFeedEntry.Shift>(single.single())
    }

    @Test
    fun consecutiveAlternatingShiftsProduceNoGapsEvenWhenUnsorted() {
        val lists = listOf(
            shift("2024-03-20", ShiftSlot.MORNING),
            shift("2024-03-21", ShiftSlot.MORNING),
            shift("2024-03-20", ShiftSlot.NIGHT),
        )

        val timeline = buildShiftFeedTimeline(lists)

        assertEquals(3, timeline.size)
        assertTrue(timeline.all { it is ShiftFeedEntry.Shift })
        assertEquals("2024-03-21", (timeline[0] as ShiftFeedEntry.Shift).list.date)
        assertEquals(ShiftSlot.MORNING, (timeline[0] as ShiftFeedEntry.Shift).list.slot)
        assertEquals("2024-03-20", (timeline[1] as ShiftFeedEntry.Shift).list.date)
        assertEquals(ShiftSlot.NIGHT, (timeline[1] as ShiftFeedEntry.Shift).list.slot)
        assertEquals("2024-03-20", (timeline[2] as ShiftFeedEntry.Shift).list.date)
        assertEquals(ShiftSlot.MORNING, (timeline[2] as ShiftFeedEntry.Shift).list.slot)
    }

    @Test
    fun twoConsecutiveNightShiftsEmitSingleMissingMorningAlert() {
        val timeline = buildShiftFeedTimeline(
            listOf(
                shift("2024-03-21", ShiftSlot.NIGHT),
                shift("2024-03-20", ShiftSlot.NIGHT),
            ),
        )

        assertEquals(3, timeline.size)
        assertIs<ShiftFeedEntry.Shift>(timeline[0])
        val gap = assertIs<ShiftFeedEntry.MissingGap>(timeline[1])
        assertIs<ShiftFeedEntry.Shift>(timeline[2])
        assertEquals(1, gap.missedCount)
        assertEquals(listOf(MissedShift("2024-03-21", ShiftSlot.MORNING)), gap.missedShifts)
        assertEquals("لیست شیفت صبح تاریخ ۱۴۰۳/۰۱/۰۲ ثبت نشده است.", gap.toPersianMessage())
    }

    @Test
    fun twoConsecutiveMorningShiftsEmitSingleMissingNightAlert() {
        val timeline = buildShiftFeedTimeline(
            listOf(
                shift("2024-03-21", ShiftSlot.MORNING),
                shift("2024-03-20", ShiftSlot.MORNING),
            ),
        )

        assertEquals(3, timeline.size)
        val gap = assertIs<ShiftFeedEntry.MissingGap>(timeline[1])
        assertEquals(1, gap.missedCount)
        assertEquals(listOf(MissedShift("2024-03-20", ShiftSlot.NIGHT)), gap.missedShifts)
        assertEquals("لیست شیفت شب تاریخ ۱۴۰۳/۰۱/۰۱ ثبت نشده است.", gap.toPersianMessage())
    }

    @Test
    fun twoToThreeMissedShiftsAreListedInlineAndLargerGapsSummarizeCompactly() {
        val smallGapTimeline = buildShiftFeedTimeline(
            listOf(
                shift("2024-03-22", ShiftSlot.MORNING),
                shift("2024-03-20", ShiftSlot.MORNING),
            ),
        )
        val smallGap = assertIs<ShiftFeedEntry.MissingGap>(smallGapTimeline[1])
        assertEquals(3, smallGap.missedCount)
        assertEquals(
            listOf(
                MissedShift("2024-03-21", ShiftSlot.NIGHT),
                MissedShift("2024-03-21", ShiftSlot.MORNING),
                MissedShift("2024-03-20", ShiftSlot.NIGHT),
            ),
            smallGap.missedShifts,
        )
        assertEquals(
            "لیست شیفت شب تاریخ ۱۴۰۳/۰۱/۰۲ ثبت نشده است.\n" +
                "لیست شیفت صبح تاریخ ۱۴۰۳/۰۱/۰۲ ثبت نشده است.\n" +
                "لیست شیفت شب تاریخ ۱۴۰۳/۰۱/۰۱ ثبت نشده است.",
            smallGap.toPersianMessage(),
        )

        val largeGapTimeline = buildShiftFeedTimeline(
            listOf(
                shift("2024-03-25", ShiftSlot.NIGHT),
                shift("2024-03-20", ShiftSlot.MORNING),
            ),
        )
        val largeGap = assertIs<ShiftFeedEntry.MissingGap>(largeGapTimeline[1])
        assertEquals(10, largeGap.missedCount)
        assertTrue(largeGap.missedShifts.isEmpty())
        assertEquals(
            "۱۰ شیفت بین ۱۴۰۳/۰۱/۰۱ تا ۱۴۰۳/۰۱/۰۶ ثبت نشده است.",
            largeGap.toPersianMessage(),
        )
    }
}
