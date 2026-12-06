# FunGlass  EProject Roadmap

Porting iOS 27 UI/UX (Status Bar, Battery Pill, and Liquid Glass surfaces) to **Vivo V27 5G (`vivo V2231`)** running **Funtouch OS 15 (Android 15, API 35)** with **ReSukiSU + Zygisk Next + Vector (Xposed API 102)**.

## Milestone Overview

| Phase | Target Package | Goal | Status |
| :--- | :--- | :--- | :--- |
| Phase 0: Discovery | `com.android.systemui` | Capture real Vivo Funtouch OS 15 class, ID, and drawable names via Vector logs | In Progress |
| Phase 1: iOS 27 Status Bar | `com.android.systemui` | iOS Wi-Fi, 4-bar signal, 5G/LTE, alarm, DND, left bold SF clock, and battery pill | In Progress |
| Phase 2: Liquid Glass QS & Notifications | `com.android.systemui` | Translucent frosted tiles, specular top rims, native Android 15 blur, glass cards | Planned |
| Phase 3: Lockscreen Polish | `com.android.systemui` | iOS-style bold SF lockscreen clock/date, glass bottom shortcuts, clean notifications | Planned |
| Phase 4: Launcher & Companion UI | `com.bbk.launcher2` & App | Glass dock pill, blurred folders, and in-app toggles/sliders in FunGlass app | Planned |

## Phase 0  ERuntime Discovery & CI Baseline
- [x] Scaffold Gradle + Kotlin + Xposed API 82 starter project
- [x] Configure cloud-only GitHub Actions debug APK build (`.github/workflows/build.yml`)
- [x] Add `AGENTS.md` and `SystemUiInspectorHook.kt` with `runCatching` guards
- [x] First GitHub Actions `assembleDebug` build passed (run 47583603621) and produced artifact `FunGlass-debug-apk`
- [x] Install `app-debug.apk` on Vivo V27 5G via `adb install -r`
- [x] Enable module in Vector for `com.android.systemui` and reload via `pkill -f com.android.systemui`
- [x] Record Vivo's live `[INSPECT]` class names, view IDs, and drawable names in `docs/vivo_v27_findings.md` (run 1, status bar + notification stack)
- [x] Add the `docs/vivo_v27_findings.md` capture template (rows stay _TBD_ until the device run)
- [x] Commit a stable debug keystore (`keystore/funglass-debug.jks`) and wire it into `signingConfigs` so `adb install -r` upgrades in place across CI builds
- [x] Verify in-place `adb install -r` upgrade on device (run 2 pass-2 build, commit `01d13f0`)
- [x] Capture QS tile tree automatically via `adb shell cmd statusbar expand-settings` / `collapse` (allowlisted in `AGENTS.md`)

## Phase 1  EiOS 27 Status Bar
- [x] Map all Wi-Fi signal levels (deep-probe confirmed child ImageViews; pipeline sets drawables post-attach)
- [ ] Map all Wi-Fi signal levels (`0`–`4`) to iOS 27 vector drawables
- [ ] Map cellular signal levels (`0`–`4`) and network badges (`5G`, `4G`, `LTE`) to iOS 27 vectors
- [x] Replace alarm, Bluetooth, and DND status icons (VoLTE pending live resource name)
- [x] Hook Vivo's battery view to render iOS horizontal pill with centered percentage & charging indicator
- [ ] Tune status bar padding, icon spacing, and left-aligned bold San Francisco clock

## Phase 2  ELiquid Glass Control Center & Notifications
- [ ] Hook Vivo Funtouch OS 15 Quick Settings tile containers (active & inactive states)
- [ ] Apply Liquid Glass `LayerDrawable` (translucent dark/light fill, `24dp`–`28dp` radius, `1dp` top specular rim)
- [ ] Add Android 15 native `RenderEffect.createBlurEffect(...)` / window background blur where supported
- [ ] Style brightness slider, volume panel, media player card, and notification cards with matching glass surfaces

## Phase 3  ELockscreen
- [ ] Identify Vivo lockscreen clock and date views from runtime logs
- [ ] Apply iOS-style bold San Francisco lockscreen typography and spacing
- [ ] Style lockscreen camera/flashlight quick shortcuts as circular Liquid Glass buttons

## Phase 4  ELauncher & Companion Settings App
- [ ] Hook `com.bbk.launcher2` for glass dock pill and blurred folder backgrounds
- [ ] Build companion UI in `MainActivity.kt` with per-feature toggles (Inspector, Status Bar, Battery Pill, Liquid Glass QS, Blur Radius)
- [ ] Wire `XSharedPreferences` (world-readable via LSPosed/Vector `MODE_WORLD_READABLE`) so settings apply on SystemUI reload without rebuilding

## Agent Tracking Rules
- Update checkboxes in this file on every merged feature.
- Log every build/test milestone and Vivo device finding in `CHANGELOG.md`.
- Never mark a task `[x]` until verified on the Vivo V27 5G with zero SystemUI crashes in Vector logs.

## Performance Budget (Vivo V27 5G)
- Zero allocations in `onDraw` / scroll callbacks; reuse cached `Drawable.ConstantState`.
- Default Liquid Glass uses lightweight translucent fills + 1dp specular rim; optional `RenderEffect` blur capped at `<= 18f` on static panels only.
- `SystemUiInspectorHook` auto-stops after 80 unique classes to keep `SystemUI` snappy.

