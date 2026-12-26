# Contributing to RasadStock

Thank you for contributing to **RasadStock**.

## Prerequisites

- JDK 21
- Android SDK platform `android-37.1` (for Android builds)

## Workflow

1. Fork the repository and branch from `main` (e.g. `feat/your-change` or `fix/your-bug`).
2. Keep `commonMain` free of JVM-only APIs (`java.time.*`, `java.util.UUID`, `String.format`).
3. Preserve append-only semantics on `stock_movements` and `shift_dispatches`.
4. Never commit real Supabase keys, `.env.local`, or private operational data.

## Verification Commands

Run from the repository root (use `.\gradlew.bat` on Windows PowerShell):

```bash
# Build Android debug APK
./gradlew :androidApp:assembleDebug

# Build Web production bundle
./gradlew :webApp:wasmJsBrowserDistribution
./gradlew :webApp:jsBrowserDistribution

# Run shared tests
./gradlew :shared:testAndroidHostTest
./gradlew :shared:wasmJsTest
./gradlew :shared:jsTest
```

## Pull Requests

- Complete the pull request checklist and include screenshots for UI changes (Light and Dark modes, RTL layout).
- Keep diffs scoped to your change with LF line endings and UTF-8 encoding (no BOM on source/markdown files).
