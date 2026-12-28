package org.example.project.domain.util

import kotlin.math.round
import org.example.project.domain.model.UnitPreset

/**
 * Returns presets ordered by [UnitPreset.sortOrder], with the primary preset first.
 */
fun List<UnitPreset>.sortedPresets(): List<UnitPreset> = sortedBy { it.sortOrder }

/**
 * Returns the primary preset (lowest [UnitPreset.sortOrder]), or `null` when empty.
 */
fun primaryPreset(presets: List<UnitPreset>): UnitPreset? = presets.minByOrNull { it.sortOrder }

/** One tick is the zero tolerance. Reject oversized operands before scaling. */
private fun ticks(value: Double): Long? {
    if (!value.isFinite() || value < 0.0 || value > MAX_QUANTITY) return null
    return round(value * QUANTITY_SCALE).toLong()
}

internal fun positiveQuantity(value: Double): Double? =
    ticks(value)?.takeIf { it > 1 }?.let { it.toDouble() / QUANTITY_SCALE }

/** Null signals an invalid adjustment. Only a decrement can remove a line. */
internal fun adjustQuantity(current: Double, delta: Double): Double? {
    val existing = ticks(current) ?: return null
    val step = ticks(kotlin.math.abs(delta))?.takeIf { it > 1 } ?: return null
    val result = if (delta < 0) existing - step else existing + step
    if (result <= 1) return 0.0
    return (result.toDouble() / QUANTITY_SCALE).takeIf { it <= MAX_QUANTITY }
}

/** Multiply in fixed point and round once, rejecting underflow and overflow. */
fun convertToBaseQuantity(enteredQty: Double, preset: UnitPreset?): Double? {
    val entered = ticks(enteredQty)?.takeIf { it > 1 } ?: return null
    val multiplier = ticks(preset?.multiplierToBase ?: 1.0)?.takeIf { it > 1 } ?: return null
    val maxProduct = MAX_QUANTITY.toLong() * QUANTITY_SCALE * QUANTITY_SCALE
    if (entered > maxProduct / multiplier) return null
    val result = (entered * multiplier + QUANTITY_SCALE / 2) / QUANTITY_SCALE
    return if (result <= 1) null else result.toDouble() / QUANTITY_SCALE
}

fun formatConversionQuantity(value: Double): String = formatQuantity(value)

/**
 * Builds the subtle Persian live conversion preview line shown below the numeric input
 * when a preset unit is selected.
 *
 * - Returns `null` when [selectedPreset] is `null` (raw `base_unit` mode).
 * - Returns `"معادل: <converted> <baseUnit>"` when [rawInput] is a valid positive number.
 * - Returns `"هر ۱ <preset.label> = <multiplier> <baseUnit>"` otherwise.
 */
fun conversionPreviewText(
    rawInput: String,
    selectedPreset: UnitPreset?,
    baseUnit: String,
): String? {
    if (selectedPreset == null) return null
    val entered = parsePositiveNumber(rawInput)
    return if (entered != null) {
        val baseQty = convertToBaseQuantity(entered, selectedPreset)
            ?: return "مقدار تبدیل‌شده خارج از محدوده است."
        "معادل: ${toPersianDigits(formatConversionQuantity(baseQty))} $baseUnit"
    } else {
        "هر ۱ ${selectedPreset.label} = ${toPersianDigits(formatConversionQuantity(selectedPreset.multiplierToBase))} $baseUnit"
    }
}

const val MAX_UNIT_PRESET_LABEL_LENGTH = 60

data class ValidatedUnitPresetInput(
    val label: String,
    val multiplierToBase: Double,
    val sortOrder: Int,
)

sealed interface UnitPresetValidationResult {
    data class Valid(val input: ValidatedUnitPresetInput) : UnitPresetValidationResult
    data class Invalid(val message: String) : UnitPresetValidationResult
}

/**
 * Validates raw form text for creating or updating a [UnitPreset] on an item.
 */
fun validateUnitPresetInput(
    rawLabel: String,
    rawMultiplier: String,
    existingPresets: List<UnitPreset>,
    excludePresetId: String? = null,
    sortOrder: Int? = null,
): UnitPresetValidationResult {
    val label = rawLabel.trim()
    if (label.isEmpty()) {
        return UnitPresetValidationResult.Invalid("نام پریست را وارد کنید.")
    }
    if (label.length > MAX_UNIT_PRESET_LABEL_LENGTH) {
        return UnitPresetValidationResult.Invalid(
            "نام پریست نباید بیشتر از ${toPersianDigits(MAX_UNIT_PRESET_LABEL_LENGTH.toString())} کاراکتر باشد.",
        )
    }
    val multiplier = parsePositiveNumber(rawMultiplier)
        ?: return UnitPresetValidationResult.Invalid("ضریب تبدیل باید عددی بیشتر از صفر باشد.")
    return validateUnitPresetValues(
        rawLabel = label,
        multiplierToBase = multiplier,
        existingPresets = existingPresets,
        excludePresetId = excludePresetId,
        sortOrder = sortOrder,
    )
}

/**
 * Validates parsed preset values for repository-level writes.
 */
fun validateUnitPresetValues(
    rawLabel: String,
    multiplierToBase: Double,
    existingPresets: List<UnitPreset>,
    excludePresetId: String? = null,
    sortOrder: Int? = null,
): UnitPresetValidationResult {
    val label = rawLabel.trim()
    if (label.isEmpty()) {
        return UnitPresetValidationResult.Invalid("نام پریست را وارد کنید.")
    }
    if (label.length > MAX_UNIT_PRESET_LABEL_LENGTH) {
        return UnitPresetValidationResult.Invalid(
            "نام پریست نباید بیشتر از ${toPersianDigits(MAX_UNIT_PRESET_LABEL_LENGTH.toString())} کاراکتر باشد.",
        )
    }
    val multiplier = positiveQuantity(multiplierToBase)
        ?: return UnitPresetValidationResult.Invalid("ضریب تبدیل خارج از محدوده است.")
    if (sortOrder != null && sortOrder < 0) {
        return UnitPresetValidationResult.Invalid("ترتیب نمایش نمی‌تواند منفی باشد.")
    }
    val normalized = normalizeSearchText(label)
    val isDuplicate = existingPresets.any { preset ->
        preset.id != excludePresetId && normalizeSearchText(preset.label) == normalized
    }
    if (isDuplicate) {
        return UnitPresetValidationResult.Invalid("پریست با نام «$label» قبلاً برای این کالا ثبت شده است.")
    }
    val resolvedSortOrder = sortOrder ?: if (excludePresetId != null) {
        existingPresets.firstOrNull { it.id == excludePresetId }?.sortOrder ?: 0
    } else {
        (existingPresets.maxOfOrNull { it.sortOrder } ?: 0) + 1
    }
    return UnitPresetValidationResult.Valid(
        ValidatedUnitPresetInput(
            label = label,
            multiplierToBase = multiplier,
            sortOrder = resolvedSortOrder,
        ),
    )
}

/**
 * Builds the live preview string shown in the Manager preset editor:
 * `"هر ۱ <label> = <multiplier> <baseUnit>"`, or `null` when input is incomplete/invalid.
 */
fun presetDefinitionPreviewText(
    rawLabel: String,
    rawMultiplier: String,
    baseUnit: String,
): String? {
    val label = rawLabel.trim()
    val unit = baseUnit.trim()
    val multiplier = parsePositiveNumber(rawMultiplier)
    if (label.isEmpty() || unit.isEmpty() || multiplier == null) return null
    return "هر ۱ $label = ${toPersianDigits(formatConversionQuantity(multiplier))} $unit"
}
