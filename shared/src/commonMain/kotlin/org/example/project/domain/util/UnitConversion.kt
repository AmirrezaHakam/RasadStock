package org.example.project.domain.util

import kotlin.math.abs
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

/**
 * Converts [enteredQty] expressed in [preset] units to the item's `base_unit` quantity.
 *
 * When [preset] is `null` (raw `base_unit` mode), returns [enteredQty] unchanged.
 * Trims only IEEE-754 binary noise beyond 6 decimal places (e.g. `3 * 0.07 -> 0.21`).
 */
fun convertToBaseQuantity(enteredQty: Double, preset: UnitPreset?): Double {
    val raw = if (preset == null) enteredQty else enteredQty * preset.multiplierToBase
    if (!raw.isFinite()) return raw
    val rounded = round(raw * 1_000_000.0) / 1_000_000.0
    return if (rounded == 0.0) 0.0 else rounded
}

/**
 * Formats a numeric quantity for conversion preview with up to 4 fractional digits
 * and no trailing zeros (ASCII digits).
 */
fun formatConversionQuantity(value: Double): String {
    if (value.isNaN() || value.isInfinite()) return ""
    val sign = if (value < 0) "-" else ""
    val scaled = round(abs(value) * 10_000.0).toLong()
    val whole = scaled / 10_000
    val fraction = (scaled % 10_000).toInt()
    if (fraction == 0) return sign + whole.toString()
    val fractionText = fraction.toString().padStart(4, '0').trimEnd('0')
    return "$sign$whole.$fractionText"
}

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
        "معادل: ${toPersianDigits(formatConversionQuantity(baseQty))} $baseUnit"
    } else {
        "هر ۱ ${selectedPreset.label} = ${toPersianDigits(formatConversionQuantity(selectedPreset.multiplierToBase))} $baseUnit"
    }
}
