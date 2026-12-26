# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Added
- Mobile PWA and Android app logo and splash screen.
- Separate login tabs, manager password change, personalized manager header, and profile bottom sheet for top-bar actions.
- Frequent-items filter (`009_add_is_frequent` migration) in the Manager stock health tab.
- Role-neutral login with auto-identified supervisor flow.
- Error-retry states, session-expiry handling, and admin dispatch toggle.
- 1-tap in-memory demo quick login for Supervisor and Manager roles.
- Light/Dark UI redesign with runtime dark theme toggle and table virtualization in Manager Dashboard.
- Repository documentation, `.env.example`, and GitHub community health templates.

### Security
- Hardened Supabase Row-Level Security (RLS) on stock movements, draft idempotency, pagination, and isolated catalog seeds.
