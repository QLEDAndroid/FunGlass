# Changelog

All notable changes, device test results, and milestones for **FunGlass** are documented in this file.

## [Unreleased]
### Phase 2D — True Full-Screen iOS 27 Control Center Overlay (2026-12-06)
- Removed `QuickQSPanel` injection: video testing proved Vivo's date/data header, 6 circular toggles and horizontal brightness bar live outside `QuickQSPanel` and paint above the injected view; further pull fell back to Funtouch's blank 15-dot expanded QS page, and shade touch interception closed the shade on slider drags.
- New full-screen `Ios27ControlCenterOverlay` (`FrameLayout`, `MATCH_PARENT x MATCH_PARENT`, initially `GONE`, added last so it stays on top) is parented ONLY to `NotificationShadeWindowView` (REA: 1080x2400, id `legacy_window_root`); the 88px `StatusBarWindowView` is never used as its parent (avoids Phase 2C strip clipping). One shared overlay instance is reused across shade-root re-attaches.
- iOS 27 split-edge pull gesture (`SplitEdgeGestureCatcher`): transparent top strip over shade + status-bar roots, `ACTION_DOWN` in top-right 40% (`x >= width * 0.60`) starts tracking, `dy > 20dp` consumes the rest of the sequence (parent `requestDisallowInterceptTouchEvent(true)`), opens the overlay, and prevents Funtouch's stock QS from ever starting. Left/center (and `x < 60%`) drags return `false`, so the normal notification shade is untouched. Catcher suspends itself while the overlay is shown.
- Overlay open animation: fade + Overshoot spring scale/translation, real full-screen blurred dark scrim (`RenderEffect.createBlurEffect(18f,18f)` on shade siblings, toggleable via `Settings.Global.funglass_cc_blur`, capped radius) + translucent `0xB8000000` scrim.
- Dismiss: swipe-up from bottom, back key (per-instance `dispatchKeyEvent` hook on the shade root's own class — avoids a second SystemUI classloader lookup that failed on Vivo reload with `ClassNotFoundException`), and tap on empty scrim outside modules.
- View polish (`Ios27ControlCenterView`): `+` button top-left and Power button top-right (long-press hint), content pinned to `statusBarHeight + 12dp`; exact 4-column Liquid Glass grid with 12dp gutters (Connectivity 2x2, Now Playing 2x2, 4 circular toggles + vertical Brightness/Volume capsules, bottom 4 action circles); `requestDisallowInterceptTouchEvent(true)` in `Slider.onTouchEvent` keeps brightness/volume drags butter-smooth and never closes the overlay; all toggles update state instantly with `BoundlessPress` spring scale feedback and `refreshFromSystem()` on open.
- Device verify (2026-12-06, commit `7526ff4`, CI run 47658836254): APK installed via `adb install -r`, SystemUI reloaded via `pkill`; logs `CC overlay attached to NotificationShadeWindowView`, `CC back-key hooked on com.android.systemui.shade.NotificationShadeWindowView`, `CC catcher attached to NotificationShadeWindowView` + `StatusBarWindowView`, `CC overlay opened/closed`; zero `[FunGlass] ERROR`, zero FATAL EXCEPTION.
### Phase 2C - iOS 27 4-Column Control Center + Funtouch QS Cleanup + Storage Hygiene (2026-12-06)
- Removed outer wrapper background: every Control Center module now floats directly over the shade.
- Strict 4-column grid (16dp outer horizontal padding, 12dp gutters): connectivity 2x2 squircle (28dp radius, 12dp inner padding, 10dp circular-button gap), Now Playing 2x2, 2x2 circular Liquid Glass toggles (Rotation Lock, Focus/DND, Flashlight, Mirroring), two full-width vertical Liquid Glass capsule sliders (Brightness/Volume) with `clipPath` bottom-rising fill + centered Sun/Speaker icons that flip tint over the fill, and 4 circular action tiles (Settings, Calculator, Camera, Timer).
- `IosControlCenterHook`: hides stock QuickQS 6-circle row, brightness bar + Auto button, date/data-usage header, pagination pager/footer (`header`, `date`, `quick_qs_panel_tile_layout`, `qs_pager`, `tile_page`, `footer`, `manage_text` + class sweeps); panel forced `WRAP_CONTENT`, injected view measured height + top/bottom margins stop notification overlap.
- `LiquidGlassHook`: notification row/background gets rounded `ViewOutlineProvider` (23dp, `clipToOutline`) so Vivo inner views cannot paint square corners.
- Storage hygiene: deleted `.tmp`, `.ci-artifact`, `.ci-out`, `out` bloat (~200 MB, `device_dump/SystemUI.apk` kept); `AGENTS.md` permanent rule: CI artifacts only in single reusable `.tmp/latest/`, deleted before each next download, no multi-MB logcat dumps on disk.
- Device verify (commit `6c8b056`, CI run 47650471754): APK installed via `adb install -r`, SystemUI reloaded via `pkill`, CC opened/collapsed via `cmd statusbar`; logs show `Ios27ControlCenterView injected into QuickQSPanel` + `attached`, stock date/header/footer/manage_text hidden; zero `[FunGlass] ERROR`, zero FATAL EXCEPTION.

### Fixed - Phase 2B Control Center injection on device (2026-12-06)
- `IosControlCenterHook`: Vivo plugin QS classes (`QuickQSPanel`, `QuickStatusBarHeader`) are not resolvable at `handleLoadPackage`, so class-target hooks never fired. Added one `View.onAttachedToWindow` hook routing by concrete class name (`contains("QuickQSPanel")` -> full inject, `QuickStatusBarHeader` -> hide, `QSPanel`/`NotificationsQuickSettingsContainer` -> hide stock + lazy retry). All callbacks `runCatching`, injection stays `post {}` + idempotent tag, ancestor guard prevents duplicate views.
- Added lazy retry injection (`scheduleLazyInject`, 6 attempts) resolving `quick_qs_panel`/`quick_settings_panel`/`expanded_qs_scroll_view` ids across systemui + vivo plugin packages.
- Device verify (commit `0fff645`, PID 2381): `Ios27ControlCenterView injected into QuickQSPanel` + `Ios27ControlCenterView attached` logged, `CC hid stock header` x2, SystemUI alive, zero `[FunGlass] ERROR`, zero FATAL EXCEPTION.
### Fixed - Phase 2B Bootloop Crash Guard (2026-12-06)
- Added `BootGuard` (SystemUI entry point): timestamps each SystemUI init in `context.cacheDir/funglass_boot_guard`; **3+ inits within 25s** => SAFE MODE, every FunGlass hook skipped for that process + `[FunGlass] SAFE MODE triggered` log. Secondary SystemUI processes excluded from the counter.
- `IosLiquidGlassDrawable`: every `RuntimeShader(...)` creation and `setFloatUniform`/`setColorFilter`/shader assignment wrapped in `runCatching`; shader failure flips to cached software rounded-rect fallback; shader coords are drawable-local (`uOrigin = 0,0`) so `drawRect(bounds)` cannot desync the SDF; software-canvas guard.
- `IosControlCenterHook`: no synchronous hierarchy mutation ? injection is always `panel.post {}` with idempotent `TAG_CC` tag + `WeakHashMap` guard; every hook callback and view mutation wrapped in `runCatching`.
- `StatusBarIconsHook`: connected Wi-Fi arcs forced crisp full-alpha `#FFFFFFFF` (`alpha=1f`, `imageAlpha=255`, `icon.setAlpha(255)`, `invalidate()`), plus `com.vivo.systemuiplugin` id fallback.
- Manual install of prior Phase 2B APK crash-looped SystemUI; this build adds the guard + hardening before reinstall.
### Phase 2B 窶・Real AGSL Liquid Glass + iOS 27 Control Center Replacement (2026-12-06)
- `IosLiquidGlassDrawable` (API 35 `android.graphics.RuntimeShader` AGSL): SDF rounded-rect + gradient normal analytic Fresnel rim (`abs(dot(grad, float2(cos(0.785), sin(0.785))))`), opposing-corner specular highlights fading along straight edges; no flat chalky white border, no vertical gray gradient. Luminous dark `#141418@0.38` inactive / `#0088FF` active / `#30D158` green fill, inner depth shadow, touch press highlight. Cached `Paint` + uniform setters, zero per-frame allocations.
- Full Control Center replacement (`IosControlCenterHook`): hooks Vivo `QuickQSPanel` / `QSPanel` container, hides stock header/pills/toggles/brightness bar (`View.GONE` / `alpha = 0f`), injects `Ios27ControlCenterView` without breaking shade expand/collapse gestures. 2x2 connectivity squircle, 2x2 Now Playing (MediaSessionManager), orientation-lock + DND tiles, vertical brightness/volume capsule sliders, flashlight/settings/calculator/camera quick actions. Old QS recolor removed from `LiquidGlassHook`.
- Notifications: `NotificationBackgroundView` upgraded to 23dp `IosLiquidGlassDrawable` with angular AGSL specular rim (no uniform chalky outline).
- `BackdropBlur` bridge: `backgroundBlurRadius` + Vivo `SafeBlurRenderView` reflection for real backdrop blur behind glass, capped radius + toggle-safe.
- Status bar: connected Wi-Fi arcs forced crisp full-alpha `#FFFFFFFF`.

### Phase 1 Polish + Phase 2A Liquid Glass (2026-12-06)
- Battery pill: iOS 27 rounded rectangle 窶・corner radius 3.5dp (was 6.5dp full capsule), 25dp x 12.5dp proportions, flat top/bottom edges (`IosBatteryPillView` + `installPill`).
- Wi-Fi: `ModernStatusBarWifiView` `wifi_signal` ImageView forced to crisp bright `#FFFFFFFF` `imageTintList` (cached ColorStateList, no colorFilter) for connected and disconnected states.
- Phase 2A DEX evidence (local REA substitute; no jadx/REA CLI on host): confirmed `com.vivo.systemui.qs.paneltile.PanelTileView`, `com.vivo.systemui.qs.tileimpl.QSTileView`, `QSTileBaseView`, AOSP `QSTileViewImpl` (`handleStateChanged`) and `NotificationBackgroundView` (`setCustomBackground(Drawable)`, `updateBackground`). Plugin-package `com.vivo.systemuiplugin.*` names also hooked defensively.
- `LiquidGlassHook`: Control Center tiles get `Ios27Tokens.getQsTileGlass` (Apple 33dp radius, `#CC0088FF` active / translucent dark inactive, 1dp top specular rim); notification cards get 23dp glass via `setCustomBackground` argument swap + one-time `updateBackground` pass. All callbacks wrapped in `runCatching`; drawables cached as `ConstantState`, no allocation in draw paths.
- AGSL single-pass shader (QWEA0) and `RenderEffect.createBlurEffect` evaluated but deferred (layered GradientDrawable meets zero-lag budget first).
### Device Test - Phase 2A Verify Run (2026-12-06)
- CI run 47605032817 green; `app-debug.apk` installed via `adb install -r`; SystemUI reloaded with `pkill -f com.android.systemui`.
- Logs: `LiquidGlass tile hooked` x4 (PanelTileView, QSTileView, QSTileBaseView, QSTileViewImpl) + `LiquidGlass notifications hooked`; module classes missing on secondary classloader are expected (Vivo plugin process).
- Control Center opened/collapsed via `cmd statusbar expand-settings`/`collapse`: zero `[FunGlass] ERROR` lines, zero crashes/ANR, SystemUI PID 6421 alive.

### Fixed - Scoped Status Bar Icon Hooks (2026-12-06)
- Rewrote `StatusBarIconsHook` from scratch (218 lines) to fix commit `7af81ae`: removed every global `ImageView` setter/draw hook (WhatsApp notification badge leak).
- Battery: `VivoBatteryMeterView` hides stock children and adds one `IosBatteryPillView` child (27dp x 13dp, `Gravity.CENTER_VERTICAL`) drawing the solid iOS 27 capsule in `onDraw` (cached Paint/RectF, no `%`, `#30D158`/`#FFFFFFFF`/`#FF9F0A`/`#FF453A`); `onBatteryLevelChanged` hooked via `hookAllMethods` updates level/charging/power-save.
- Signal: `SignalDrawable.draw` draws official `ios_ic_signal_0..4` from `level & 0xFF`. Wi-Fi: only `ModernStatusBarWifiView` is hooked; its `wifi_signal` ImageView swaps to `ios_ic_wifi_0..4`.
- `AGENTS.md`: added rule 0 REA-First (evidence before OEM hooks; no ad-hoc DEX scanners, no chunked `.tmp/dexscan*` reads).
### Added 窶・Apple-Exact Tokens + Official Status Bar Vectors (2026-12-06)
- `Ios27Tokens`: Apple Figma Kit exact values 窶・System Blue `#0088FF`, Destructive Red `#FF383C`, Liquid Glass active blue `0xCC0088FF`, radii 33dp (CC tiles) / 25dp (glass buttons) / 23dp + 26dp (notifications).
- `StatusBarIconsHook`: all three status-bar groups render official extracted Apple vectors:
  - **Battery (`VivoBatteryMeterView`)**: solid 27ﾃ・3dp iOS 27 capsule via `BatteryPillDrawable` (translucent track + proportional solid fill `#30D158` charging / `#FFFFFFFF` normal / `#FF9F0A` low-power / `#FF453A` 竕､20%, right terminal nub, centered bold digits without `%`, black text over bright fill, view forced VISIBLE + lazy pill creation).
  - **Cellular (`SignalDrawable.draw`)**: official `ios_ic_signal_0..4` from live level (DarkIconDispatcher tint preserved), 4-bar fallback.
  - **Wi-Fi (`ModernStatusBarWifiView` / `wifi_signal`)**: official `ios_ic_wifi_0..4` with `imageTintList`/colorFilter preserved through `swapToKit`.
- Bundled pixel-exact Apple vectors `ios_ic_signal_0..4`, `ios_ic_wifi_0..4`, `ios_ic_battery_pill`, `ios_ic_faceid` + `docs/IOS27_APPLE_EXTRACTED_SPECS.md`.
- `ROADMAP.md`: added Phase 5 窶・Built-in iOS 27 Apps Suite (`<activity-alias>` per-app toggles; Tier 1 Calculator/Notes/Clock/Voice Memos, Tier 2 Weather/Calendar/Files/Gallery, Tier 3 Settings/Phone/Camera with SmoothCam-style `CONTROL_ZOOM_RATIO` fluid zoom; reuse `apple_ios27_app_icons_webp/`).
### Device Test - Phase 1 iOS 27 Status Bar (2026-12-06)
- Commit cfa6479 + compile fix 5b7aa0f: ENABLE_INSPECTOR = false (zero inspection overhead), StatusBarIconsHook resource map (Wi-Fi 0-4, signal 0-4, alarm/DND/BT, 5G/4G/LTE badges), and VivoBatteryMeterView iOS pill (BatteryPillDrawable, cached paints, Ios27Tokens semantic colors).
- GitHub Actions run 47589617963 green; artifact FunGlass-debug-apk installed via `adb install -r` (in-place, stable keystore).
- Reloaded SystemUI via pkill -f com.android.systemui; logs confirm Phase1 ImageView setters hooked, Phase1 VivoBatteryMeterView hooked, Phase1 resource replacements applied: 6/69, and Battery pill installed (3x).
- Zero [FunGlass] ERROR lines, zero SystemUI crashes/ANR, zero new [INSPECT] lines after disable; SystemUI PID stayed alive.
- Note: resource-name match is 6/69 on Vivo's actual drawable names, so most swaps flow through the post-attach setImageResource/setImageDrawable hooks; VoLTE icon replacement still pending.
### Device Test - Phase 0 Discovery Run 1 (2026-12-06)
- Installed `app-debug.apk` (`dev.funglass.xposed`) on vivo V2231 via `adb install -r`; reloaded SystemUI with `adb shell su -c "pkill -f com.android.systemui"`.
- Module load confirmed: `[FunGlass] Hooking com.android.systemui` + `Inspector attached=true maxEntries=80`.
- Inspector captured 80 unique classes in ~3s and auto-paused; zero SystemUI crashes/ANR in logcat.
- Confirmed: `PhoneStatusBarView` (`status_bar`), `StatusIconContainer` (`statusIcons`), `Clock` (`clock`), `VivoBatteryMeterView` (`batteryRemainingIcon`), `ModernStatusBarMobileView` (`mobile_combo`), `ModernStatusBarWifiView` (`wifi_combo`), `NotificationBackgroundView` (`backgroundNormal`), `NotificationStackScrollLayout` (`notification_stack_scroller`).
- Gap: 80-entry cap hit on keyguard/magazine views before QS tiles; drawable names not yet enumerated. Second pass with tighter filter planned.
- Findings recorded in `docs/vivo_v27_findings.md`; Phase 0 checkboxes ticked in `ROADMAP.md`.

### Device Test - Phase 0 Discovery Run 2 (2026-12-06)
- Installed pass 2 APK (commit `55c974c`) after one-time uninstall of run 1 APK (signature changed to stable debug keystore `keystore/funglass-debug.jks`).
- Reloaded SystemUI via `adb shell su -c "pkill -f com.android.systemui"`; user opened Control Center to attach QS tiles.
- Pass 2 inspector active: `Inspector pass=2 attached=true maxEntries=160`.
- Captured 47 unique classes + 24 deep-probe child lines; zero SystemUI crashes.
- QS classes confirmed: `QSTileView`, `QSIconViewImpl`, `SignalTileView`, `AlphaControlledSignalTileView`, `PanelTileView`, `QuickStatusBarHeader`, `PagedTileLayout`, `SideLabelTileLayout`, `QQSPanelTileLayout`.
- Deep-probe children of `ModernStatusBarWifiView` (`wifi_signal`, `wifi_in`, `wifi_out`), `ModernStatusBarMobileView` (`mobile_signal`, `mobile_type`, `ims_indicator`, `mobile_roaming`, `mobile_in`, `mobile_out`), and `VivoBatteryMeterView` (`VivoLandBatteryIconView`) recorded.
- Findings updated in docs/vivo_v27_findings.md; ROADMAP.md checkboxes ticked.

### Device Test - Phase 0 Stable-Signature Verify (2026-12-06)
- Pushed commit `01d13f0` (stable debug keystore + pass 2 run 2 docs); GitHub Actions run `47587228872` completed green; artifact `FunGlass-debug-apk` downloaded and installed.
- One-time `adb uninstall dev.funglass.xposed` (old APK used ephemeral CI cert), then `adb install -r` installed commit `01d13f0`; a second `adb install -r` succeeded in place, confirming all future builds share one signature.
- Reloaded SystemUI via `adb shell su -c "pkill -f com.android.systemui"`; opened/closed Control Center via new allowlisted `cmd statusbar expand-settings` / `collapse`.
- Inspector re-captured 148 `[INSPECT]` lines (full QS tile tree, deep probes); zero `[FunGlass] ERROR` lines and zero SystemUI crashes.
- `AGENTS.md` updated: allowlisted statusbar expand/collapse commands and documented `gh.exe` full path.

### Build
- GitHub Actions run `47583603621` (Build Debug APK) completed green on commit `a823888`; artifact `FunGlass-debug-apk` (4.4 MB, `app-debug.apk`) published.

### Changed
- Added stable debug signing config (`signingConfigs.funGlassDebug`) + committed `keystore/funglass-debug.jks` so all CI builds share one certificate and `adb install -r` upgrades in place.
- SystemUiInspectorHook: allocation-free case-insensitive keyword filter, extra clock/network/notification coverage, and a bounded 80-entry inspector log.
- Added docs/vivo_v27_findings.md capture template for the Phase 0 device run.

### Fixed
- Hardened `Ios27Tokens` cached `Drawable.ConstantState` fields with `@Volatile` for SystemUI cross-thread access and removed the unused `Color` import.

### Planned
- Capture Vivo V27 5G (`PD2269JF_EX_A_15.2.22.0.W20`) live `SystemUI` class and drawable names via `SystemUiInspectorHook`.
- Wire exact Vivo drawable replacements for Wi-Fi `0`窶伝4`, cellular `0`窶伝4`, `5G`/`LTE`, and battery pill.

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
- Xposed framework verified active: `Vector 2.2 (3120 ﾂｷ API 102)` running on `Zygisk Next 1.5.3` with `emulated-soft-reboot.sh`.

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

