package org.example.project.domain.model

data class DailyOutflowPoint(
    val dateIso: String,
    val totalQuantity: Double,
    val morningQuantity: Double,
    val nightQuantity: Double,
    val dispatchCount: Int,
)

data class ItemOutflowReport(
    val itemId: String,
    val daysWindow: Int,
    val points: List<DailyOutflowPoint>,
    val totalOutflow: Double,
    val avgDailyOutflow: Double,
    val peakPoint: DailyOutflowPoint?,
    val morningTotal: Double,
    val nightTotal: Double,
)
