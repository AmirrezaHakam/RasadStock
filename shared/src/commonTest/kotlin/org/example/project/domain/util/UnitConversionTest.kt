package org.example.project.domain.util

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import org.example.project.domain.model.UnitPreset

class UnitConversionTest {

    private val packKgPreset = UnitPreset(
        id = "p-pack",
        itemId = "item-coffee",
        label = "بسته",
        multiplierToBase = 0.07,
        sortOrder = 0,
    )

    private val cartonKgPreset = UnitPreset(
        id = "p-carton",
        itemId = "item-coffee",
        label = "کارتن",
        multiplierToBase = 0.7,
        sortOrder = 1,
    )

    private val bottleCountPreset = UnitPreset(
        id = "p-bottle",
        itemId = "item-cap",
        label = "بطری",
        multiplierToBase = 250.0,
        sortOrder = 0,
    )

    @Test
    fun primaryPresetFollowsLowestSortOrder() {
        val unsorted = listOf(cartonKgPreset, packKgPreset)
        assertEquals(packKgPreset, primaryPreset(unsorted))
        assertEquals(listOf(packKgPreset, cartonKgPreset), unsorted.sortedPresets())
        assertNull(primaryPreset(emptyList()))
    }

    @Test
    fun convertsIntegerAndDecimalPresetQuantitiesToBaseUnit() {
        // Eliminates IEEE-754 artifact (3 * 0.07 = 0.21000000000000002)
        assertEquals(0.21, convertToBaseQuantity(3.0, packKgPreset))
        assertEquals(250.0, convertToBaseQuantity(1.0, bottleCountPreset))
        assertEquals(625.0, convertToBaseQuantity(2.5, bottleCountPreset))
        assertEquals(0.105, convertToBaseQuantity(1.5, packKgPreset))
        assertEquals(1.4, convertToBaseQuantity(2.0, cartonKgPreset))
    }

    @Test
    fun switchingToBaseUnitLeavesQuantityUnchanged() {
        assertEquals(3.0, convertToBaseQuantity(3.0, null))
        assertEquals(0.21, convertToBaseQuantity(0.21, null))
        assertEquals(2.5, convertToBaseQuantity(2.5, null))
    }

    @Test
    fun formatsConversionPreviewInPersianForPresetAndHidesForBaseUnit() {
        assertEquals("معادل: ۰.۲۱ کیلوگرم", conversionPreviewText("3", packKgPreset, "کیلوگرم"))
        assertEquals("معادل: ۰.۲۱ کیلوگرم", conversionPreviewText("۳", packKgPreset, "کیلوگرم"))
        assertEquals("معادل: ۰.۱۰۵ کیلوگرم", conversionPreviewText("۱٫۵", packKgPreset, "کیلوگرم"))
        assertEquals("معادل: ۲۵۰ عدد", conversionPreviewText("1", bottleCountPreset, "عدد"))
        assertEquals("هر ۱ بسته = ۰.۰۷ کیلوگرم", conversionPreviewText("", packKgPreset, "کیلوگرم"))
        assertEquals("هر ۱ بسته = ۰.۰۷ کیلوگرم", conversionPreviewText("abc", packKgPreset, "کیلوگرم"))
        assertNull(conversionPreviewText("3", null, "کیلوگرم"))
        assertNull(conversionPreviewText("", null, "کیلوگرم"))
    }

    @Test
    fun formatsConversionQuantityWithUpToFourDecimalsAndNoTrailingZeros() {
        assertEquals("250", formatConversionQuantity(250.0))
        assertEquals("0.21", formatConversionQuantity(0.21000000000000002))
        assertEquals("0.105", formatConversionQuantity(0.105))
        assertEquals("0.0025", formatConversionQuantity(0.0025))
    }

    @Test
    fun validatesUnitPresetInputAndHandlesPersianDigitsAndDuplicates() {
        val existing = listOf(packKgPreset, cartonKgPreset)

        // Happy path with Persian digits and whitespace trimming
        val added = assertIs<UnitPresetValidationResult.Valid>(
            validateUnitPresetInput("  ۱ اسلیو  ", "۲۵٫۵", existing),
        )
        assertEquals("۱ اسلیو", added.input.label)
        assertEquals(25.5, added.input.multiplierToBase)
        assertEquals(2, added.input.sortOrder)

        // Arabic digits accepted
        val arabic = assertIs<UnitPresetValidationResult.Valid>(
            validateUnitPresetInput("بسته بزرگ", "١٢", existing),
        )
        assertEquals(12.0, arabic.input.multiplierToBase)

        // Blank and oversized labels rejected
        assertIs<UnitPresetValidationResult.Invalid>(validateUnitPresetInput("   ", "10", existing))
        assertIs<UnitPresetValidationResult.Invalid>(
            validateUnitPresetInput("ا".repeat(MAX_UNIT_PRESET_LABEL_LENGTH + 1), "10", existing),
        )

        // Non-positive and non-numeric multipliers rejected
        for (bad in listOf("", "0", "۰", "-5", "abc")) {
            assertIs<UnitPresetValidationResult.Invalid>(validateUnitPresetInput("اسلیو", bad, existing))
        }
        for (bad in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY)) {
            assertIs<UnitPresetValidationResult.Invalid>(validateUnitPresetValues("اسلیو", bad, existing))
        }

        // Duplicate label rejected on add (including Arabic ك vs Persian ک)
        assertIs<UnitPresetValidationResult.Invalid>(validateUnitPresetInput("  کارتن ", "5", existing))
        assertIs<UnitPresetValidationResult.Invalid>(validateUnitPresetInput("كارتن", "5", existing))

        // Self-label allowed when editing same preset, preserving sortOrder
        val editedSelf = assertIs<UnitPresetValidationResult.Valid>(
            validateUnitPresetInput("کارتن", "1.4", existing, excludePresetId = cartonKgPreset.id),
        )
        assertEquals(1.4, editedSelf.input.multiplierToBase)
        assertEquals(cartonKgPreset.sortOrder, editedSelf.input.sortOrder)

        // Editing to another preset's label rejected
        assertIs<UnitPresetValidationResult.Invalid>(
            validateUnitPresetInput("بسته", "1.4", existing, excludePresetId = cartonKgPreset.id),
        )

        // Negative sortOrder rejected
        assertIs<UnitPresetValidationResult.Invalid>(
            validateUnitPresetInput("جدید", "2", existing, sortOrder = -1),
        )
    }

    @Test
    fun formatsPresetDefinitionPreviewForManagerEditor() {
        assertEquals("هر ۱ کارتن = ۱۲ عدد", presetDefinitionPreviewText("  کارتن  ", "۱۲", "عدد"))
        assertEquals("هر ۱ بسته = ۰.۲۵ کیلوگرم", presetDefinitionPreviewText("بسته", "۰٫۲۵", "کیلوگرم"))
        assertNull(presetDefinitionPreviewText("  ", "12", "عدد"))
        assertNull(presetDefinitionPreviewText("کارتن", "0", "عدد"))
        assertNull(presetDefinitionPreviewText("کارتن", "abc", "عدد"))
        assertNull(presetDefinitionPreviewText("کارتن", "12", " "))
    }

    @Test
    fun conversionChecksBothOperandsAndProductBeforeScaling() {
        val tiny = packKgPreset.copy(multiplierToBase = 0.0002)
        assertEquals(1_000_000.0, convertToBaseQuantity(4000.0, bottleCountPreset))
        assertNull(convertToBaseQuantity(4000.0002, bottleCountPreset))
        assertNull(convertToBaseQuantity(0.5, tiny))
        assertEquals(0.0002, convertToBaseQuantity(1.0, tiny))
        assertEquals(0.105, convertToBaseQuantity(1.5, packKgPreset))
        for (invalid in listOf(-1.0, 0.0, 0.0001, 1_000_001.0, 1e303, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertNull(convertToBaseQuantity(invalid, tiny))
            assertNull(convertToBaseQuantity(0.5, tiny.copy(multiplierToBase = invalid)))
            assertIs<UnitPresetValidationResult.Invalid>(validateUnitPresetValues("بسته", invalid, emptyList()))
        }
        assertEquals("مقدار تبدیل‌شده خارج از محدوده است.", conversionPreviewText("4001", bottleCountPreset, "عدد"))
    }

    @Test
    fun accumulationAndSubtractionUseTheSamePrecisionAsPreview() {
        var qty = 0.0
        repeat(20) { qty = checkNotNull(adjustQuantity(qty, 0.05)) }
        assertEquals(1.0, qty)
        assertEquals(0.0, adjustQuantity(qty, -1.0))
        assertEquals(0.0, adjustQuantity(1.0001, -1.0))
        assertEquals(0.0002, adjustQuantity(1.0002, -1.0))
        assertNull(adjustQuantity(1_000_000.0, 1.0))
        assertNull(adjustQuantity(Double.MAX_VALUE, Double.MAX_VALUE))
        assertEquals("1.2345", formatConversionQuantity(1.2345))
        assertEquals(formatQuantity(1.2345), formatConversionQuantity(1.2345))
    }
}
