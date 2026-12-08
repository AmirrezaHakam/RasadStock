---
trigger: glob
globs: "**/ui/**/*.kt"
description: Persian RTL Compose rules - Vazirmatn resources, global LayoutDirection, digit normalization, CSV BOM.
---

# Compose UI Rules (Persian / RTL)

## Typography: Vazirmatn from Compose Resources

- Load all three weights inside a `@Composable` typography factory, never as top-level `val`:

```kotlin
@Composable
fun vazirmatnFamily(): FontFamily = FontFamily(
    Font(Res.font.vazirmatn_regular, FontWeight.Normal),
    Font(Res.font.vazirmatn_medium, FontWeight.Medium),
    Font(Res.font.vazirmatn_bold, FontWeight.Bold),
)
```

- Import `org.jetbrains.compose.resources.Font` (composable) — do not use `androidx.compose.ui.text.font.Font(resId)` or Android `R.font`.
- Use the generated `org.example.project.generated.resources.Res` accessors; never hardcode asset paths.
- Apply the family to `MaterialTheme` typography; do not leave any text style on the default font.
- Font files live only in `shared/src/commonMain/composeResources/font/`; they must be bundled on both Android and wasmJs.

## Global RTL

- The single root `App()` must be wrapped in:

```kotlin
CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) { ... }
```

- Do not override `LocalLayoutDirection` per-screen; RTL is global.
- Use `Icons.AutoMirrored.*` (for example `Icons.AutoMirrored.Filled.ArrowBack`) for all directional icons. Plain `Icons.Filled.ArrowBack` / `ArrowForward` are forbidden.
- Prefer start/end padding and alignment instead of left/right.

## Color palette

- Never hardcode arbitrary hex colors in UI screens; always use `MaterialTheme.colorScheme.*` and `AppThemeTokens.statusColors` from `org.example.project.theme`.
- Keep the 5-color brand palette (`#DAD7CD` Timberwolf, `#A3B18A` Sage, `#588157` FernGreen, `#3A5A40` HunterGreen, `#344E41` PineForest) with refined surface hierarchy:
  - `background` = `#F4F3EE` (`WarmPaper`, clean light warm paper canvas)
  - `surface` = `#FFFFFF` (`CrispSurface`, elevated cards and tables)
  - `surfaceVariant` = `#ECEAE3` (`SoftCanvas`, table headers, search inputs, secondary panels)
  - `outlineVariant` = `#DAD7CD` (`Timberwolf`, crisp `1.dp` card borders and table dividers)
  - `outline` = `#A3B18A` (`Sage`, active chip borders and subtle accents)
  - `primary` = `#3A5A40` (`HunterGreen`, primary CTAs and active navigation)
  - `secondary` = `#588157` (`FernGreen`, positive actions and healthy indicators)
  - `onBackground` / `onSurface` = `#344E41` (`PineForest`, high-contrast primary text)
  - `onSurfaceVariant` / `AppThemeTokens.statusColors.mutedText` = `#52665B` (`MutedPine`, metadata and subtitles)

## Digit normalization

- Normalize Persian (`۰-۹`, U+06F0–U+06F9) and Arabic-Indic (`٠-٩`, U+0660–U+0669) digits to ASCII `0-9` before any numeric parsing in `commonMain`:

```kotlin
fun normalizeDigits(input: String): String = buildString(input.length) {
    for (ch in input) {
        append(
            when (ch) {
                in '۰'..'۹' -> '0' + (ch - '۰')
                in '٠'..'٩' -> '0' + (ch - '٠')
                else -> ch
            }
        )
    }
}
```

- Never call `toInt()` / `toDouble()` / `toLong()` on raw user input; normalize first.
- Keep timestamps UTC in storage; convert to Jalali (Shamsi) with pure Kotlin in `commonMain`. No `java.time.*` in `commonMain`.

## CSV export

- Every generated CSV string must start with the UTF-8 BOM `\uFEFF`, otherwise Excel corrupts Persian text:

```kotlin
const val UTF8_BOM = "\uFEFF"
val csv = UTF8_BOM + buildString { /* header + rows */ }
```

- Quote fields containing `,`, `"`, or newlines and escape inner quotes by doubling them.
