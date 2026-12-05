# Changelog

All notable changes, device test results, and milestones for **FunGlass** are documented in this file.

## [Unreleased]
### Build
- GitHub Actions run `47583603621` (Build Debug APK) completed green on commit `a823888`; artifact `FunGlass-debug-apk` (4.4 MB, `app-debug.apk`) published.

### Changed
- SystemUiInspectorHook: allocation-free case-insensitive keyword filter, extra clock/network/notification coverage, and a bounded 80-entry inspector log.
- Added docs/vivo_v27_findings.md capture template for the Phase 0 device run.

### Fixed
- Hardened `Ios27Tokens` cached `Drawable.ConstantState` fields with `@Volatile` for SystemUI cross-thread access and removed the unused `Color` import.

### Planned
- Capture Vivo V27 5G (`PD2269JF_EX_A_15.2.22.0.W20`) live `SystemUI` class and drawable names via `SystemUiInspectorHook`.
- Wire exact Vivo drawable replacements for Wi-Fi `0`–`4`, cellular `0`–`4`, `5G`/`LTE`, and battery pill.

## [0.1.0-alpha] - 2026-12-05
### Added
- Initial Kotlin + Gradle 8.9 + Xposed API 82 starter project (`FunGlass_Starter.zip`).
- Cloud-only GitHub Actions workflow (`.github/workflows/build.yml`) for zero-local-SDK APK builds.
- `AGENTS.md` with device specs (`vivo V2231`, Funtouch OS 15 / Android 15, ReSukiSU + Zygisk Next 1.5.3 + Vector 2.2) and `runCatching` crash-safety policy.
- `SystemUiInspectorHook.kt` (Phase 0) to log live Vivo `SystemUI` view classes and resource IDs into Vector logs.
- `StatusBarIconsHook.kt` (Phase 1 scaffold) with initial iOS 27 vector drawables (`ios_ic_wifi_4.xml`, `ios_ic_signal_4.xml`, `ios_ic_alarm.xml`).
- `LiquidGlassHook.kt` (Phase 2 scaffold) with cached lightweight `LayerDrawable` (zero per-state allocation, zero software blur overhead) for `QSTileViewImpl`.
- Merged `ROADMAP.md` and `CHANGELOG.md` plus Vivo V27 lightweight performance guardrails (80-entry cap on `SystemUiInspectorHook`, zero background services).
- `MainActivity.kt` companion app entry screen.

### Device Baseline Verified (Pre-Module)
- System font & emoji layer active via `SFUIDisplay_Magisk_Module_v1.7c_Nembus_Bold_Fix.zip` (DirectBind, 27 system fonts + Apple Color Emoji).
- Xposed framework verified active: `Vector 2.2 (3120 · API 102)` running on `Zygisk Next 1.5.3` with `emulated-soft-reboot.sh`.

---

## Entry Template (For Codex / Contributors)
Use this format for every new release or milestone commit:

```markdown
## [0.x.y] - YYYY-MM-DD
### Added / Changed / Fixed
- Short description of the hook, drawable, or UI change.
### Tested On
- Device/ROM: Vivo V27 5G (Funtouch OS 15, API 35)
- Reload method: `pkill -f com.android.systemui` / Soft Reboot
- Result: Pass / Issues noted in Vector Log
```
