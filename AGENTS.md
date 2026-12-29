# AGENTS.md

## Project Goal

RasadStock (رصد انبار) — pilot Persian RTL inventory and shift warehouse-dispatch platform (Android + Web `wasmJs` via KMP/Compose Multiplatform, backed by Supabase Free Tier).

## Module Layout

`:shared` holds all shared Compose UI (`App()`), `composeResources`, domain models, repositories, and `supabase-kt` dependencies; `:androidApp` and `:webApp` are thin entry points only.

## Non-Negotiable Stack Locks

- Supabase SDK locked to stable `3.9.0` via BOM `io.github.jan-tennert.supabase:bom:3.9.0` and `io.github.jan.supabase.*` imports (no `4.x` / `io.supabase.*`).
- Android `minSdk = 26` in both `:androidApp` and `:shared`.
- Ktor engines: `ktor-client-okhttp` in `:shared` `androidMain`, `ktor-client-js` in `:shared` `wasmJsMain`.
- Append-only ledger: never issue `UPDATE` or `DELETE` on `stock_movements` or `shift_dispatches`.
- Pilot scope cut: no Room, SQLDelight, or WorkManager yet; keep `InventoryRepository` behind an interface with client-side `kotlin.uuid.Uuid` IDs.
- No JVM-only APIs (`java.time.*`, `java.util.UUID`, `String.format`) inside `commonMain`.

## Persian (RTL) and Wasm Hard Rules

- Wrap root `App()` in `CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl)`.
- Load `Vazirmatn` from `composeResources/font/` inside a `@Composable` typography factory (`Res.font.vazirmatn_regular`, `vazirmatn_medium`, `vazirmatn_bold`).
- Use `Icons.AutoMirrored.*` for directional icons.
- Normalize Persian (`۰-۹`) and Arabic (`٠-٩`) digits to ASCII `0-9` before numeric parsing in `commonMain`.
- Convert UTC timestamps to Jalali (Shamsi) dates via pure Kotlin in `commonMain`.
- Prefix generated CSV exports with `\uFEFF` (UTF-8 BOM).
- NEVER create or modify `.kt`, `.sql`, or `.md` files using PowerShell (`Set-Content`, `Out-File`, redirection) or `bash`. ALWAYS use native `write`/`edit` tools so files stay clean UTF-8 without BOM and Persian literals are never corrupted.
- NEVER weaken or delete failing test assertions (e.g. replacing `assertEquals` with `isNotBlank()`). Fix the production code instead.

## Verification Gates

- `gradlew.bat :androidApp:assembleDebug`
- `gradlew.bat :webApp:wasmJsBrowserDistribution`
- `gradlew.bat :shared:wasmJsTest` and the Android host unit test task in `:shared`.

## Tool Routing

- **Context7 (MCP):** Query before writing code against fast-moving libraries (Next.js, Compose Multiplatform, Tailwind, PyTorch).
- **Spec / Track Workflow (Conductor adaptation):** Use `spec-architect` / `spec-and-contract-first` for specs and `track-plan` / `track-status` / `track-revert` under `SPECS/<track-id>/plan.md` before multi-file implementation.
- **Single-Task Loop Mode (Ralph Loop adaptation):** Only run inside `track-plan` when explicitly requested, one `[ ]` task per iteration, with a max-iteration cap, verification gate, and no auto-commits.
- **CodeRabbit:** Configured via `.coderabbit.yaml` for PR-level security (OWASP Top 10:2025) and logic reviews.
- **Mobbin:** Manual reference screenshots attached by the user when building/refactoring a screen, mapped to repo design tokens (`DESIGN.md`, `design-system-tokens`, `ui-accessibility-and-states`).
