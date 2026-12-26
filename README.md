# RasadStock (رصد انبار)

[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.21-7F52FF?logo=kotlin&logoColor=white)](https://kotlinlang.org/)
[![Compose Multiplatform](https://img.shields.io/badge/Compose%20Multiplatform-1.13.0-4285F4?logo=jetpackcompose&logoColor=white)](https://www.jetbrains.com/compose-multiplatform/)
[![Platforms](https://img.shields.io/badge/Platforms-Android%20%7C%20Web%20(Wasm%2FJS)-brightgreen)](#tech-stack--architecture)

A Kotlin Multiplatform and Compose Multiplatform Persian RTL inventory management and shift warehouse-dispatch application targeting Android and Web (Wasm/JS), backed by Supabase.

## Key Features

- **Cross-Platform Shared Architecture:** Single Compose Multiplatform codebase in `shared/` powering Android (`androidApp/`) and Web PWA (`webApp/`).
- **Role-Based Inventory & Dispatch Workflows:** Separate Supervisor and Manager views with role-based login, manager stock health dashboard with frequent-items filter, table virtualization, and shift dispatch toggles.
- **Append-Only Inventory Ledger:** Immutable `stock_movements` and `shift_dispatches` tables enforced with Supabase PostgreSQL migrations and Row-Level Security (RLS) policies.
- **Multi-Branch Support:** Schema and seed workflows supporting multi-branch catalog and user provisioning.
- **Persian RTL & Jalali Calendar:** Full RTL layout direction, bundled Vazirmatn font, Persian/Arabic digit normalization, pure-Kotlin Jalali (Shamsi) date conversion, Light/Dark theme toggle, and UTF-8 BOM CSV exports.
- **Interactive Demo Mode:** 1-tap in-memory demo quick login for Supervisor and Manager roles.

## Tech Stack & Architecture

- **Language:** Kotlin (`2.4.21`)
- **UI Framework:** Compose Multiplatform (`1.13.0`), Material 3 (`1.13.0`)
- **Networking & Serialization:** Ktor (`3.6.0` — OkHttp on Android, JS engine on Web), `kotlinx-serialization-json` (`1.11.0`), `kotlinx-datetime` (`0.8.0`)
- **Backend:** Supabase (`supabase-kt` `3.9.0` — Auth, PostgREST, Realtime) + SQL migrations in `supabase/`
- **Modules:**
  - `shared/` — Shared Compose UI (`App()`), resources, domain models, repositories, and tests
  - `androidApp/` — Android entry point (`minSdk 26`, `targetSdk 37`)
  - `webApp/` — Web (Kotlin/Wasm & Kotlin/JS) PWA entry point

## Prerequisites

- **JDK 21** (Temurin recommended, matching CI)
- **Android SDK** with platform `android-37.1` (for Android builds)
- **Gradle Wrapper** (`./gradlew` or `.\gradlew.bat`)

## Installation & Quick Start

Clone the repository:

```bash
git clone https://github.com/AmirrezaHakam/RasadStock.git
cd RasadStock
```

Copy `.env.example` to `.env.local` and supply your Supabase project values (or configure `SUPABASE_URL` and `SUPABASE_ANON_KEY` in your build environment):

```bash
cp .env.example .env.local
```

> On Windows PowerShell, use `.\gradlew.bat` in place of `./gradlew`.

### Run & Build

- **Android debug build:**
  ```bash
  ./gradlew :androidApp:assembleDebug
  ```
- **Web development server (Wasm — modern browsers):**
  ```bash
  ./gradlew :webApp:wasmJsBrowserDevelopmentRun
  ```
- **Web development server (JS — broader browser support):**
  ```bash
  ./gradlew :webApp:jsBrowserDevelopmentRun
  ```
- **Web production distributions:**
  ```bash
  ./gradlew :webApp:wasmJsBrowserDistribution
  ./gradlew :webApp:jsBrowserDistribution
  ```

### Run Tests

```bash
# Android host unit tests
./gradlew :shared:testAndroidHostTest

# Web tests
./gradlew :shared:wasmJsTest
./gradlew :shared:jsTest
```

## Configuration & Environment Variables

| Variable | Description | Example |
| :--- | :--- | :--- |
| `SUPABASE_URL` | Supabase project base URL | `https://your-project.supabase.co` |
| `SUPABASE_ANON_KEY` | Supabase public anonymous API key | `your-supabase-anon-key` |

See [.env.example](.env.example) for the template. Never commit real keys or `.env.local`.

## Project Structure

```text
.
├── androidApp/               # Android application entry point
├── webApp/                   # Kotlin/Wasm & Kotlin/JS web entry point
├── shared/                   # Shared Compose UI, domain models, repositories & tests
├── supabase/                 # SQL migrations, RLS policies & seed scripts
├── docs/                     # Catalog template and documentation
├── scripts/                  # Helper scripts
├── gradle/                   # Version catalog (libs.versions.toml) & Gradle wrapper
├── build.gradle.kts          # Root Gradle build script
└── settings.gradle.kts       # Multi-module Gradle configuration
```

## Contributing & Security

- Please read [CONTRIBUTING.md](CONTRIBUTING.md) before submitting pull requests.
- To report a security issue, see [SECURITY.md](SECURITY.md).
- Notable changes are tracked in [CHANGELOG.md](CHANGELOG.md).

## License

No license file is currently present in this repository. All rights reserved by the repository owner unless otherwise specified.
