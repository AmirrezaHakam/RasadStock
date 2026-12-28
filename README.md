<div align="center">
  <img src="docs/media/logo.png" width="100" alt="RasadStock warehouse logo">
  <h1>RasadStock</h1>
  <p lang="fa" dir="rtl">رصد انبار</p>
  <p>A warehouse inventory app for cafés and hospitality teams to record shift outflows and track stock across branches.</p>
  <p>
    <img src="https://img.shields.io/badge/Kotlin-Multiplatform-6946B8?style=flat" alt="Kotlin Multiplatform">
    <img src="https://img.shields.io/badge/Compose-Multiplatform-315C9B?style=flat" alt="Compose Multiplatform">
    <img src="https://img.shields.io/badge/Platforms-Android%20%2B%20Web-3A5A40?style=flat" alt="Android and Web">
    <img src="https://img.shields.io/badge/Backend-Supabase-25614B?style=flat" alt="Supabase">
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-344E41?style=flat" alt="MIT License"></a>
  </p>
  <p>
    <a href="#overview">Overview</a> ·
    <a href="#screenshots">Screenshots</a> ·
    <a href="#features">Features</a> ·
    <a href="#architecture">Architecture</a> ·
    <a href="#setup">Setup</a> ·
    <a href="#roadmap">Roadmap</a>
  </p>
</div>

## Overview

- **Shift supervisors** record what leaves the warehouse using the units they handle on shift.
- **Warehouse managers** compare stock on hand with daily usage, identify items running low and review dispatch history.

For example, a supervisor can enter two bags of coffee. With a 500 g bag preset, the app previews a 1,000 g withdrawal before submission. The warehouse tracks the same item in grams across shifts.

## Screenshots

<table>
  <tr>
    <th width="41%">Inventory Dashboard — Desktop</th>
    <th width="41%">Stock &amp; Unit Management — Desktop</th>
    <th width="18%">Mobile Inventory View</th>
  </tr>
  <tr>
    <td valign="top"><a href="docs/media/screen-dashboard.png"><img src="docs/media/screen-dashboard.png" width="100%" alt="Persian inventory dashboard with stock alerts, category filters and estimated days remaining"></a></td>
    <td valign="top"><a href="docs/media/screen-inventory.png"><img src="docs/media/screen-inventory.png" width="100%" alt="Coffee bean outflow chart showing quantities in grams and the morning and night shift breakdown"></a></td>
    <td valign="top"><a href="docs/media/screen-mobile.png"><img src="docs/media/screen-mobile.png" width="100%" alt="Phone layout with inventory cards, daily usage and stock adjustment controls"></a></td>
  </tr>
</table>

Select an image for a full-size view. All quantities come from sample data.

## Features

- **Shift dispatch** — Choose the shift and supervisor, enter item quantities and review the dispatch.
- **Unit conversion** — Managers define item-specific units. Staff see the equivalent base quantity as they type.
- **Daily outflow** — Compare 7, 14 or 30 days of usage and inspect a single day by shift.
- **Inventory control** — Filter by category, record adjustments and review estimated days of stock remaining.
- **Persian interface** — Right-to-left layouts, Jalali dates and support for Persian and Arabic digits.
- **Demo fixtures** — An in-memory inventory repository supplies a sample catalog, stock movements and shift history for testing.

## Architecture

```mermaid
flowchart TD
    A[Android] --> S[Shared Compose UI and inventory rules]
    W[Web · JS and Wasm] --> S
    S --> R[InventoryRepository]
    R --> P[Supabase]
    R --> F[In-memory fixtures]
```

The shared code converts quantities before recording a dispatch. An append-only ledger keeps a history of stock movements.

### Project structure

```text
RasadStock/
├── androidApp/   Android application
├── webApp/       Browser entry point and web assets
├── shared/       Compose screens, domain logic, repositories and tests
├── supabase/     Database migrations and access policies
├── docs/media/   Brand assets and screenshots
└── gradle/       Wrapper and dependency versions
```

## Setup

### Prerequisites

Use JDK 21, Android SDK Platform 37.1 and a current browser with WebAssembly support. Set `JAVA_HOME` and `ANDROID_HOME` to your local installations. Run the included Gradle wrapper from the repository root. In PowerShell, replace `sh gradlew` with `.\gradlew.bat`.

### Configure a development workspace

The standard app opens a Supabase sign-in screen. Use an isolated development project with the [database migrations](supabase/migrations), a test account and a branch membership. Apply migrations in numeric order when setting up a fresh database.

Create a local `.env.local` at the repository root using the development project's URL and public anonymous key.

```dotenv
SUPABASE_URL=https://<project-ref>.supabase.co
SUPABASE_ANON_KEY=<development-anon-key>
```

Gradle also accepts these environment variables. Nonblank file values take precedence. Rebuild after changing them. Use only client-safe values because the app bundles this configuration.

**Fixture previews** use a separate launch path. The screenshots were captured by passing `FakeInventoryRepository.createDemo(role)` to `App(repository = ...)` in a temporary launcher. The standard sign-in screen has no demo switch.

### Run locally

Choose one web target and open the local URL printed by Gradle.

```sh
# WebAssembly
sh gradlew :webApp:wasmJsBrowserDevelopmentRun

# JavaScript
sh gradlew :webApp:jsBrowserDevelopmentRun
```

For Android, open the repository in Android Studio and run `androidApp` on an emulator or device. To build a debug APK from the terminal, run `sh gradlew :androidApp:assembleDebug`.

### Verification

```sh
# Android host tests and browser tests
sh gradlew :shared:testAndroidHostTest
sh gradlew :shared:wasmJsTest :shared:jsTest

# Web distributions
sh gradlew :webApp:wasmJsBrowserDistribution :webApp:jsBrowserDistribution
```

The [GitHub Pages workflow](.github/workflows/deploy-pages.yml) publishes the JavaScript distribution.

## Roadmap

Proposals for discussion include a one-command fixture preview, clearer explanations for low-stock estimates and a comparison of outflow across consecutive weeks.

## Contributing

See the [contribution guide](CONTRIBUTING.md) for reproduction steps and review expectations. Check the [changelog](CHANGELOG.md) for unreleased changes.

## Security

Use synthetic examples in public reports. Follow the [security policy](SECURITY.md) for private disclosure and data handling.

## Author

[Amirreza Hakam](https://github.com/AmirrezaHakam) · [MIT License](LICENSE)
