# FunGlass — AI Agent / Codex Instructions

## Target Device & Environment
- **Device**: Vivo V27 5G (`vivo V2231`, MediaTek Dimensity 7200 / MT6886)
- **OS**: Funtouch OS 15 (Android 15, API 35, `PD2269JF_EX_A_15.2.22.0.W20`)
- **Root Stack**: RootMyVivo (temp root) + ReSukiSU + Zygisk Next 1.5.3 + Vector 2.2 (Xposed API 102)
- **Host**: Low-storage Windows laptop — **DO NOT** require local Android Studio or Android SDK installs. All APK builds run on GitHub Actions (`.github/workflows/build.yml`).

## Architecture Rules
0. **REA-First Rule**: Before writing or rewriting any OEM-specific hook (Vivo SystemUI, battery, signal, Wi-Fi), gather evidence with the `reverse-engineer-anything`/REA skills or existing inspector logs. Never write ad-hoc DEX scanners, never read `.tmp/dexscan*` in chunks, and never guess Vivo class/view/drawable names.
1. **Zero SystemUI Crash Policy**: Wrap EVERY Xposed hook callback (`beforeHookedMethod`, `afterHookedMethod`, `handleLoadPackage`, `handleInitPackageResources`) in `runCatching { ... }.onFailure { XposedBridge.log("[FunGlass] ERROR: $it") }`.
2. **Runtime Discovery First**: Before writing OEM-specific hooks for Vivo's `SystemUI`, use `SystemUiInspectorHook.kt` logs from Vector -> Log to confirm exact Vivo class names, view IDs, and drawable resource names.
3. **Testing Loop (No Full Reboot)**:
   - Push changes to GitHub -> download `app-debug.apk` from GitHub Actions Artifacts.
   - Install via `adb install -r app-debug.apk`.
   - Reload SystemUI without losing temp root: `adb shell su -c "pkill -f com.android.systemui"`.
   - Inspect logs in Vector -> Log or `adb logcat -s LSPosed-Bridge`.
   - GitHub CLI may not be in PATH; use full path `"C:\Program Files\GitHub CLI\gh.exe"` for `gh run watch`, `gh run download`, and `gh run list`.

## Storage Hygiene (PERMANENT)
- Download every CI artifact into the single reusable folder `.tmp/latest/`.
- Delete `.tmp/latest` (and its contents) before downloading the next APK.
- Never create `.ci-artifact/`, `.ci-out/`, or `out/`.
- Never save multi-MB logcat dumps to disk; inspect with `adb logcat -d ... | Select-Object -Last 40` instead.
- Keep `device_dump/SystemUI.apk` intact for REA evidence.

## Performance & Lightweight Rules (Vivo V27 5G / Dimensity 7200)
- **Zero-Lag Budget**: Never allocate drawables, paints, or objects inside `onDraw`, `onLayout`, or scrolling callbacks. Cache `Drawable.ConstantState` or reuse instances.
- **Blur Discipline**: Default Liquid Glass surfaces to lightweight translucent `LayerDrawable` + 1dp top specular rim (zero GPU blur cost). Only apply Android 15 `RenderEffect.createBlurEffect(...)` on static, non-scrolling panels with a capped radius (`<= 18f`) and always keep it toggleable.
- **No Background Services**: Do not add persistent daemons, timers, or polling loops inside `SystemUI`.
- **Bounded Inspector**: `SystemUiInspectorHook` must cap its log entries (`MAX_LOG_ENTRIES = 80`) and stay disabled in release builds so `View.onAttachedToWindow` stays fast.
- **Documentation Hygiene**: Update `ROADMAP.md` checkboxes and append every milestone/test entry to `CHANGELOG.md`.

## Strict Phone & ADB Safety Rules (NON-NEGOTIABLE)
When the Vivo V27 5G is connected via ADB, you are ONLY allowed to run these commands:
- `adb devices`
- `adb install -r <path-to-app-debug.apk>` (ONLY for package `dev.funglass.xposed`)
- `adb shell su -c "pkill -f com.android.systemui"` (reload SystemUI without losing temp root)
- `adb shell cmd statusbar expand-settings` (open Control Center; adb full path is `C:\adb\adb.exe`)
- `adb shell cmd statusbar collapse` (close Control Center)
- Read-only inspection: `adb logcat -d`, `adb shell pm path ...`, `adb shell uiautomator dump /sdcard/ui.xml`, and `adb pull`
- One-time exception (user-authorized): `adb uninstall dev.funglass.xposed` ONLY when the installed module APK predates the committed debug keystore (`keystore/funglass-debug.jks`) and `adb install -r` fails with `INSTALL_FAILED_UPDATE_INCOMPATIBLE`. After that single uninstall every build shares one signature and `adb install -r` upgrades in place.

STRICTLY FORBIDDEN (never run under any circumstance):
- NEVER run `adb reboot`, `adb reboot bootloader`, `adb reboot recovery`, or `su -c reboot` (full reboot wipes RootMyVivo temp root).
- NEVER write, delete, or remount `/system`, `/product`, `/vendor`, `/system_ext`, or `/data/adb/modules/*` (do not touch ReSukiSU, Zygisk Next, Vector, Hybrid Mount, or the San Francisco font module).
- NEVER run `pm uninstall`, `pm clear`, `rm -rf` on `/data` or `/sdcard`, or touch any user app (WhatsApp, RootMyVivo, ReSukiSU, etc.).
- NEVER run `fastboot` or flash any partition.
- If a hook causes SystemUI to freeze or loop, STOP immediately, revert the hook, rebuild, and inform the user.


## iOS 27 1:1 Design Kit
- Always follow `docs/IOS27_DESIGN_KIT.md` and reuse `dev.funglass.xposed.kit.Ios27Tokens` + `res/drawable/ios_ic_*.xml` for all UI surfaces and status-bar icons so styling stays 1:1 consistent.
