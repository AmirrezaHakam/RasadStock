package org.example.project.data

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.example.project.domain.model.DailyOutflowPoint
import org.example.project.domain.model.ItemOutflowReport
import org.example.project.domain.model.ShiftSlot
import org.example.project.domain.util.localShiftTime
import kotlin.time.Instant

@Serializable
internal data class OutflowMovement(
    @SerialName("dispatch_id") val dispatchId: String?,
    @SerialName("created_at") val createdAt: String,
    @SerialName("delta_base") val deltaBase: Double,
)

@Serializable
internal data class OutflowDispatch(
    val id: String,
    @SerialName("shift_date") val date: String?,
    @SerialName("shift_slot") val slot: ShiftSlot?,
    @SerialName("shift_label") val label: String,
    @SerialName("submitted_at") val submittedAt: String?,
)

private class DayTotals {
    var morning = 0.0
    var night = 0.0
    val dispatches = mutableSetOf<String>()
}

internal fun aggregateOutflow(
    itemId: String,
    days: Int,
    today: LocalDate,
    movements: List<OutflowMovement>,
    headers: Map<String, OutflowDispatch>,
): ItemOutflowReport {
    val totals = (days - 1 downTo 0).associate { today.minus(it, DateTimeUnit.DAY).toString() to DayTotals() }
    for (movement in movements) {
        val header = headers[movement.dispatchId]
        val shiftDate = header?.date?.takeUnless { it == "-infinity" || it == "infinity" }
        val local by lazy { localShiftTime(Instant.parse(movement.createdAt), "Asia/Tehran") }
        val day = totals[shiftDate ?: local.date.toString()] ?: continue
        val slot = when (header?.label) {
            "شیفت شب", "شیفت عصر" -> ShiftSlot.NIGHT
            else -> header?.slot ?: ShiftSlot.entries.find { it.label == header?.label } ?: ShiftSlot.atHour(local.hour)
        }
        if (slot == ShiftSlot.MORNING) day.morning -= movement.deltaBase else day.night -= movement.deltaBase
        movement.dispatchId?.let(day.dispatches::add)
    }
    val points = totals.map { (date, day) ->
        DailyOutflowPoint(date, day.morning + day.night, day.morning, day.night, day.dispatches.size)
    }
    val total = points.sumOf { it.totalQuantity }
    return ItemOutflowReport(
        itemId, days, points, total, total / days,
        peakPoint = points.maxByOrNull { it.totalQuantity }?.takeIf { it.totalQuantity > 0 },
        morningTotal = points.sumOf { it.morningQuantity },
        nightTotal = points.sumOf { it.nightQuantity },
    )
}
