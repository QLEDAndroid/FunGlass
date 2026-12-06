# FunGlass 遯ｶ繝ｻProject Roadmap

Porting iOS 27 UI/UX (Status Bar, Battery Pill, and Liquid Glass surfaces) to **Vivo V27 5G (`vivo V2231`)** running **Funtouch OS 15 (Android 15, API 35)** with **ReSukiSU + Zygisk Next + Vector (Xposed API 102)**.

## Milestone Overview

| Phase | Target Package | Goal | Status |
| :--- | :--- | :--- | :--- |
| Phase 0: Discovery | `com.android.systemui` | Capture real Vivo Funtouch OS 15 class, ID, and drawable names via Vector logs | In Progress |
| Phase 1: iOS 27 Status Bar | `com.android.systemui` | iOS Wi-Fi, 4-bar signal, 5G/LTE, alarm, DND, left bold SF clock, and battery pill | In Progress |
| Phase 2: Liquid Glass QS & Notifications | `com.android.systemui` | Translucent frosted tiles, specular top rims, native Android 15 blur, glass cards | In Progress |
| Phase 3: Lockscreen Polish | `com.android.systemui` | iOS-style bold SF lockscreen clock/date, glass bottom shortcuts, clean notifications | Planned |
| Phase 4: Launcher & Companion UI | `com.bbk.launcher2` & App | Glass dock pill, blurred folders, and in-app toggles/sliders in FunGlass app | Planned |
| Phase 5: Built-in iOS 27 Apps Suite | `com.android.systemui` & system apps | Real iOS 27 app UIs via `<activity-alias>` per-app toggles (Tier 1-3) + SmoothCam fluid zoom | Planned |

## Phase 0 遯ｶ繝ｻRuntime Discovery & CI Baseline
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

## Phase 1 遯ｶ繝ｻiOS 27 Status Bar
- [x] Map all Wi-Fi signal levels (deep-probe confirmed child ImageViews; pipeline sets drawables post-attach)
- [x] Map all Wi-Fi signal levels (`0`遯ｶ莨・`) to iOS 27 vector drawables
- [x] Map cellular signal levels (`0`遯ｶ莨・`) and network badges (`5G`, `4G`, `LTE`) to iOS 27 vectors
- [x] Replace alarm, Bluetooth, and DND status icons (VoLTE pending live resource name)
- [x] Hook Vivo's battery view to render iOS horizontal pill with centered percentage & charging indicator
- [x] Adopt Apple Figma Kit exact tokens in `Ios27Tokens` (`#0088FF` blue, `#FF383C` red, 33dp tile / 25dp button / 23dp+26dp notification radii)
- [x] Render official extracted `ios_ic_signal_0..4` / `ios_ic_wifi_0..4` vectors in all three status-bar groups (battery 27x13dp capsule, cellular, Wi-Fi with DarkIconDispatcher tint preserved)
- [x] iOS 27 battery rounded rectangle (3.5dp radius, 25dp x 12.5dp) + crisp `#FFFFFFFF` Wi-Fi tint
- [ ] Tune status bar padding, icon spacing, and left-aligned bold San Francisco clock

## Phase 2 遯ｶ繝ｻLiquid Glass Control Center & Notifications

- [x] Hook Vivo Funtouch OS 15 Quick Settings tile containers (active & inactive states) - `PanelTileView`, `QSTileView`, `QSTileBaseView`, `QSTileViewImpl` (Phase 2A; superseded by full replacement below)
- [x] Phase 2B: real GPU AGSL Liquid Glass (`IosLiquidGlassDrawable`, API 35 `RuntimeShader`) - SDF rounded rect + analytic normal, angular Fresnel specular rim, dark `#141418@0.38` / blue `#0088FF` / green `#30D158` luminous fills, inner depth shadow, press highlight, cached Paint + zero per-frame allocations
- [x] Phase 2B: full iOS 27 Control Center replacement (`IosControlCenterHook` + `Ios27ControlCenterView`) - stock Funtouch OS QS header/pills/toggles/brightness bar hidden via `View.GONE`; 2x2 connectivity + 2x2 Now Playing squircles, orientation-lock/DND tiles, two vertical glass capsule sliders (brightness/volume), flashlight/settings/calculator/camera quick actions
- [x] Phase 2B: notification cards (`NotificationBackgroundView`) upgraded to 23dp AGSL Liquid Glass with angular specular rim; stock QS recolor logic removed from `LiquidGlassHook`
- [x] Phase 2B: native backdrop blur bridge (`BackdropBlur`: `backgroundBlurRadius` / Vivo `SafeBlurRenderView` reflection, capped radius, toggle-safe)
- [x] Phase 2B: Wi-Fi status-bar arcs forced to crisp full-alpha `#FFFFFFFF`
- [x] Phase 2B crash-loop hardening: `BootGuard` safe mode (3+ SystemUI inits in 25s => skip all hooks, log `[FunGlass] SAFE MODE triggered`), guard file in SystemUI `cacheDir`
- [x] Phase 2B crash-loop hardening: `IosLiquidGlassDrawable` all `RuntimeShader`/uniform calls in `runCatching`, drawable-local shader coords, software/fallback rounded-rect path
- [x] Phase 2B crash-loop hardening: `IosControlCenterHook` injects only via `post {}` with idempotent tag guard; every callback/service call in `runCatching`
- [x] Phase 2B crash-loop hardening: Wi-Fi arcs forced full alpha (`imageAlpha=255`, `setAlpha(255)`)
- [x] Device verify Phase 2B (2026-12-06): commit 0fff645 installed, SystemUI PID 2381 stable; logs `Ios27ControlCenterView injected into QuickQSPanel` + `attached`; zero `[FunGlass] ERROR`, zero FATAL EXCEPTION. Vivo plugin QS panel receives injection via `View.onAttachedToWindow` class-name routing (plugin classes not resolvable at init).

### Phase 2D — True Full-Screen iOS 27 Control Center Overlay
- [x] Removed QuickQSPanel injection (stock QS lives outside it and repaints above injected view)
- [x] Full-screen `Ios27ControlCenterOverlay` (MATCH_PARENT, GONE initially, elevated) parented only to `NotificationShadeWindowView` (1080x2400, never clipped to 88px StatusBarWindowView)
- [x] iOS 27 split-edge pull gesture: top-right 40% (`x >= 60% width`) + dy > 20dp opens iOS CC and consumes the sequence so Funtouch QS never opens; left/center drags untouched
- [x] Dismiss on bottom swipe-up, back key (per-instance `dispatchKeyEvent` hook), and tap on empty scrim
- [x] 4-column Liquid Glass grid, 12dp gutters, `requestDisallowInterceptTouchEvent(true)` on brightness/volume sliders
- [x] Device verify (2026-12-06, commit 7526ff4, CI run 47658836254): overlay/catcher attached + back-key hooked on `NotificationShadeWindowView`; zero `[FunGlass] ERROR`, zero FATAL EXCEPTION
## Phase 3 遯ｶ繝ｻLockscreen
- [ ] Identify Vivo lockscreen clock and date views from runtime logs
- [ ] Apply iOS-style bold San Francisco lockscreen typography and spacing
- [ ] Style lockscreen camera/flashlight quick shortcuts as circular Liquid Glass buttons

## Phase 4 遯ｶ繝ｻLauncher & Companion Settings App
- [ ] Hook `com.bbk.launcher2` for glass dock pill and blurred folder backgrounds
- [ ] Build companion UI in `MainActivity.kt` with per-feature toggles (Inspector, Status Bar, Battery Pill, Liquid Glass QS, Blur Radius)
- [ ] Wire `XSharedPreferences` (world-readable via LSPosed/Vector `MODE_WORLD_READABLE`) so settings apply on SystemUI reload without rebuilding

## Phase 5 郢晢ｽｻBuilt-in iOS 27 Apps Suite
Replace Android default apps with real iOS 27 UI using `<activity-alias>` per-app toggles so each app can be enabled/disabled independently without touching the real Activity.

- [ ] **Tier 1 遯ｶ繝ｻCore Utilities**: Calculator, Notes, Clock, Voice Memos (real iOS 27 layout + SF typography + Liquid Glass controls)
- [ ] **Tier 2 遯ｶ繝ｻInformation**: Weather, Calendar, Files, Gallery (iOS 27 list/grid styling + glass headers)
- [ ] **Tier 3 遯ｶ繝ｻSystem**: Settings, Phone, Camera (real iOS 27 UI; Camera with **SmoothCam-style fluid zoom** driven by `CONTROL_ZOOM_RATIO` for buttery 0.5x-10x pinch-zoom)
- [ ] Register `<activity-alias>` per app in `AndroidManifest.xml` so each replacement is individually toggleable; default disabled, enabled per-user
- [ ] Bundle the 94 extracted Apple iOS 27 system app icons from `apple_ios27_app_icons_webp/` into `mipmap-xxxhdpi` for 1:1 icon fidelity
- [ ] Reuse `Ios27Tokens` colors (`#0088FF` / `#FF383C`) and corner radii (`33dp` tiles / `25dp` buttons / `23-26dp` cards) across every Tier UI
- [ ] Verify zero SystemUI crashes / ANR with all three tiers enabled on Vivo V27 5G
## Agent Tracking Rules
- Update checkboxes in this file on every merged feature.
- Log every build/test milestone and Vivo device finding in `CHANGELOG.md`.
- Never mark a task `[x]` until verified on the Vivo V27 5G with zero SystemUI crashes in Vector logs.

## Performance Budget (Vivo V27 5G)
- Zero allocations in `onDraw` / scroll callbacks; reuse cached `Drawable.ConstantState`.
- Default Liquid Glass uses lightweight translucent fills + 1dp specular rim; optional `RenderEffect` blur capped at `<= 18f` on static panels only.
- `SystemUiInspectorHook` auto-stops after 80 unique classes to keep `SystemUI` snappy.

