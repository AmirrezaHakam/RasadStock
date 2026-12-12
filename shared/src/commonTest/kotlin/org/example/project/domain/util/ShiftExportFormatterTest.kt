package org.example.project.domain.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.example.project.domain.model.ShiftItem
import org.example.project.domain.model.ShiftList
import org.example.project.domain.model.ShiftSlot

class ShiftExportFormatterTest {

    @Test
    fun shiftCsvIncludesBomJalaliDateSupervisorAndEscapedPersianFields() {
        val list = ShiftList(
            branchId = "branch-main",
            date = "2024-03-20",
            slot = ShiftSlot.MORNING,
            supervisorName = "علی \"سرشیفت\", اول",
            lastUpdated = "2024-03-20T09:00:00Z",
            submissions = 2,
            itemCount = 2,
            totalQuantity = 12.5,
        )
        val items = listOf(
            ShiftItem(itemId = "1", name = "شیر, پرچرب", unit = "میلی‌لیتر", quantity = 2500.0),
            ShiftItem(itemId = "2", name = "دانه قهوه", unit = "گرم", quantity = 12.5),
        )

        val csv = buildShiftCsv(list, items)

        assertTrue(csv.startsWith("\uFEFF"))
        val lines = csv.removePrefix("\uFEFF").split("\r\n").filter { it.isNotEmpty() }
        assertEquals("تاریخ (شمسی),شیفت,مسئول شیفت,نام کالا,واحد,مقدار کل", lines[0])
        assertEquals(
            "۱۴۰۳/۰۱/۰۱,شیفت صبح,\"علی \"\"سرشیفت\"\", اول\",\"شیر, پرچرب\",میلی‌لیتر,2500",
            lines[1],
        )
        assertEquals(
            "۱۴۰۳/۰۱/۰۱,شیفت صبح,\"علی \"\"سرشیفت\"\", اول\",دانه قهوه,گرم,12.5",
            lines[2],
        )
    }

    @Test
    fun shiftCsvFallsBackWhenSupervisorBlank() {
        val list = ShiftList(
            branchId = "branch-main",
            date = "2024-03-21",
            slot = ShiftSlot.NIGHT,
            supervisorName = "   ",
            lastUpdated = "2024-03-21T20:00:00Z",
            submissions = 1,
            itemCount = 1,
            totalQuantity = 3.0,
        )
        val csv = buildShiftCsv(list, listOf(ShiftItem("1", "لیوان", "عدد", 3.0)))

        assertTrue(csv.contains("۱۴۰۳/۰۱/۰۲,شیفت شب,ثبت نشده,لیوان,عدد,3"))
    }

    @Test
    fun periodSummaryCsvIncludesBomHeaderAndRows() {
        val items = listOf(
            ShiftItem(itemId = "1", name = "دانه قهوه", unit = "گرم", quantity = 1500.0),
            ShiftItem(itemId = "2", name = "شیر, پرچرب", unit = "میلی‌لیتر", quantity = 4000.25),
        )

        val csv = buildPeriodSummaryCsv("۷ روزه (۱۴۰۳/۰۱/۰۱ تا ۱۴۰۳/۰۱/۰۷)", items)

        assertTrue(csv.startsWith("\uFEFF"))
        val lines = csv.removePrefix("\uFEFF").split("\r\n").filter { it.isNotEmpty() }
        assertEquals("بازه گزارش,نام کالا,واحد,مجموع خروج", lines[0])
        assertEquals("۷ روزه (۱۴۰۳/۰۱/۰۱ تا ۱۴۰۳/۰۱/۰۷),دانه قهوه,گرم,1500", lines[1])
        assertEquals("۷ روزه (۱۴۰۳/۰۱/۰۱ تا ۱۴۰۳/۰۱/۰۷),\"شیر, پرچرب\",میلی‌لیتر,4000.25", lines[2])
    }
}
