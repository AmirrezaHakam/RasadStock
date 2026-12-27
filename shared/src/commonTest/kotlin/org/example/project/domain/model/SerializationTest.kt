package org.example.project.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class SerializationTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun reorderSummaryMatchesViewShape() {
        val decoded = json.decodeFromString(
            ReorderSummaryItem.serializer(),
            """
            {
              "item_id": "9b2c1d3e-0000-0000-0000-000000000001",
              "name": "شیر پرچرب",
              "category": "لبنیات",
              "base_unit": "میلی‌لیتر",
              "safety_stock_base": 5000,
              "current_stock": 12000.5,
              "avg_daily_burn": 900.25,
              "est_days_remaining": 13.3,
              "suggested_biweekly_order": 12554,
              "stock_status": "LOW"
            }
            """.trimIndent(),
        )

        assertEquals("شیر پرچرب", decoded.name)
        assertEquals(StockStatus.LOW, decoded.stockStatus)
        assertEquals(13.3, decoded.estDaysRemaining)
    }

    @Test
    fun catalogAndPresetUseSnakeCaseKeys() {
        val encoded = json.encodeToString(
            CatalogItem(
                id = "item-1",
                name = "دانه قهوه",
                category = "قهوه",
                baseUnit = "گرم",
                safetyStockBase = 1000.0,
                presets = listOf(UnitPreset("p1", "item-1", "بسته", 1000.0, 1)),
            ),
        )

        assertTrue(encoded.contains("\"base_unit\""))
        assertTrue(encoded.contains("\"safety_stock_base\""))
        assertTrue(encoded.contains("\"presets\""))
    }

    @Test
    fun movementAndDispatchDecodeSnakeCase() {
        val movement = json.decodeFromString(
            StockMovementRecord.serializer(),
            """
            {
              "id": "m1",
              "item_id": "item-1",
              "item_name": "شیر",
              "dispatch_id": "d1",
              "delta_base": -2000,
              "movement_type": "WITHDRAWAL",
              "reported_by": "u1",
              "note": "بار",
              "created_at": "2024-03-19T20:30:00Z"
            }
            """.trimIndent(),
        )
        val dispatch = json.decodeFromString(
            ShiftDispatchRecord.serializer(),
            """
            {
              "id": "d1",
              "shift_label": "شیفت صبح",
              "submitted_by": "u1",
              "submitted_by_name": "انباردار",
              "submitted_at": "2024-03-19T20:30:00Z",
              "lines": []
            }
            """.trimIndent(),
        )

        assertEquals(MovementType.WITHDRAWAL, movement.movementType)
        assertEquals(-2000.0, movement.deltaBase)
        assertEquals("d1", dispatch.id)
        assertEquals("شیفت صبح", dispatch.shiftLabel)
    }

    @Test
    fun lastContextIgnoresUnknownKeysAndCorruptData() {
        val storage = object : org.example.project.platform.DraftStorage {
            val data = mutableMapOf<String, String>()
            override fun read(key: String) = data[key]
            override fun write(key: String, value: String?) {
                if (value == null) data.remove(key) else data[key] = value
            }
        }
        storage.write(
            "rasad.shift.v1.u1.context",
            """{"branchId":"b1","shiftDateIso":"2024-03-20","shiftSlot":"NIGHT","supervisorId":null,"supervisorName":"x","futureField":42}""",
        )
        val context = org.example.project.platform.ShiftRecords.lastContext(storage, "u1")
        assertEquals("b1", context?.branchId)
        assertEquals("x", context?.supervisorName)

        storage.write("rasad.shift.v1.u2.context", "not-json")
        assertEquals(null, org.example.project.platform.ShiftRecords.lastContext(storage, "u2"))
    }

    @Test
    fun catalogItemDeserializesIsFrequentWithFalseDefault() {
        val withoutFlag = json.decodeFromString(
            CatalogItem.serializer(),
            """
            {
              "id": "item-1",
              "name": "رول پرینتر",
              "category": "متفرقه و اداری",
              "base_unit": "رول"
            }
            """.trimIndent(),
        )
        val withFlag = json.decodeFromString(
            CatalogItem.serializer(),
            """
            {
              "id": "item-2",
              "name": "چای سیاه",
              "category": "چای و دمنوش",
              "base_unit": "گرم",
              "is_frequent": true
            }
            """.trimIndent(),
        )

        assertEquals(false, withoutFlag.isFrequent)
        assertEquals(true, withFlag.isFrequent)
    }

    @Test
    fun reorderSummaryAndCatalogSupportUncountedNullAliasesAndOpeningBalance() {
        val uncounted = json.decodeFromString(
            ReorderSummaryItem.serializer(),
            """
            {
              "item_id": "item-u",
              "name": "چای سبز",
              "category": "چای",
              "base_unit": "گرم",
              "safety_stock_base": 100,
              "current_stock": null,
              "avg_daily_burn": 0,
              "est_days_remaining": null,
              "suggested_biweekly_order": 100,
              "stock_status": "HEALTHY",
              "is_counted": false
            }
            """.trimIndent(),
        )
        assertEquals(null, uncounted.currentStock)
        assertEquals(false, uncounted.isCounted)
        assertTrue(uncounted.isUncounted)

        val itemWithAliases = json.decodeFromString(
            CatalogItem.serializer(),
            """
            {
              "id": "item-a",
              "name": "شیر بادام",
              "category": "مواد اولیه",
              "base_unit": "میلی‌لیتر",
              "aliases": ["Almond Milk", "شیر گیاهی"]
            }
            """.trimIndent(),
        )
        assertEquals(listOf("Almond Milk", "شیر گیاهی"), itemWithAliases.aliases)

        val opening = json.decodeFromString(
            StockMovementRecord.serializer(),
            """
            {
              "id": "m-open",
              "item_id": "item-a",
              "delta_base": 0,
              "movement_type": "OPENING_BALANCE",
              "reported_by": "u1"
            }
            """.trimIndent(),
        )
        assertEquals(MovementType.OPENING_BALANCE, opening.movementType)
        assertEquals(0.0, opening.deltaBase)
    }

    @Test
    fun shiftVoucherAndDispatchMovementDecodeSnakeCase() {
        val voucher = json.decodeFromString(
            ShiftVoucher.serializer(),
            """
            {
              "id": "v1",
              "branch_id": "b1",
              "shift_date": "2026-12-28",
              "shift_type": "MORNING",
              "status": "OPEN",
              "created_by": "u1",
              "items": [
                {
                  "id": "vi1",
                  "voucher_id": "v1",
                  "item_id": "item-milk",
                  "qty_base": 1500.5
                }
              ]
            }
            """.trimIndent(),
        )
        assertEquals(ShiftVoucherStatus.OPEN, voucher.status)
        assertEquals(ShiftSlot.MORNING, voucher.shiftType)
        assertEquals(1, voucher.items.size)
        assertEquals(1500.5, voucher.items.single().qtyBase)

        val dispatchMovement = json.decodeFromString(
            StockMovementRecord.serializer(),
            """
            {
              "id": "m-disp",
              "item_id": "item-milk",
              "batch_id": "v1",
              "delta_base": -1500.5,
              "movement_type": "DISPATCH",
              "reported_by": "u1"
            }
            """.trimIndent(),
        )
        assertEquals(MovementType.DISPATCH, dispatchMovement.movementType)
        assertEquals("v1", dispatchMovement.batchId)
        assertEquals(-1500.5, dispatchMovement.deltaBase)
    }
}
