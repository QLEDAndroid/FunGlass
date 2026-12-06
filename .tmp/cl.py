path = 'CHANGELOG.md'
s = open(path, encoding='utf-8-sig').read()
entry = '''## [Unreleased]
### Phase 1 Polish + Phase 2A Liquid Glass (2026-12-06)
- Battery pill: iOS 27 rounded rectangle \u2014 corner radius 3.5dp (was 6.5dp full capsule), 25dp x 12.5dp proportions, flat top/bottom edges (`IosBatteryPillView` + `installPill`).
- Wi-Fi: `ModernStatusBarWifiView` `wifi_signal` ImageView forced to crisp bright `#FFFFFFFF` `imageTintList` (cached ColorStateList, no colorFilter) for connected and disconnected states.
- Phase 2A DEX evidence (local REA substitute; no jadx/REA CLI on host): confirmed `com.vivo.systemui.qs.paneltile.PanelTileView`, `com.vivo.systemui.qs.tileimpl.QSTileView`, `QSTileBaseView`, AOSP `QSTileViewImpl` (`handleStateChanged`) and `NotificationBackgroundView` (`setCustomBackground(Drawable)`, `updateBackground`). Plugin-package `com.vivo.systemuiplugin.*` names also hooked defensively.
- `LiquidGlassHook`: Control Center tiles get `Ios27Tokens.getQsTileGlass` (Apple 33dp radius, `#CC0088FF` active / translucent dark inactive, 1dp top specular rim); notification cards get 23dp glass via `setCustomBackground` argument swap + one-time `updateBackground` pass. All callbacks wrapped in `runCatching`; drawables cached as `ConstantState`, no allocation in draw paths.
- AGSL single-pass shader (QWEA0) and `RenderEffect.createBlurEffect` evaluated but deferred (layered GradientDrawable meets zero-lag budget first).
### Device Test - Phase 2A Verify Run (2026-12-06)
- CI run 47605032817 green; `app-debug.apk` installed via `adb install -r`; SystemUI reloaded with `pkill -f com.android.systemui`.
- Logs: `LiquidGlass tile hooked` x4 (PanelTileView, QSTileView, QSTileBaseView, QSTileViewImpl) + `LiquidGlass notifications hooked`; module classes missing on secondary classloader are expected (Vivo plugin process).
- Control Center opened/collapsed via `cmd statusbar expand-settings`/`collapse`: zero `[FunGlass] ERROR` lines, zero crashes/ANR, SystemUI PID 6421 alive.

'''
s = s.replace('## [Unreleased]\n', '## [Unreleased]\n' + entry, 1)
open(path,'w',encoding='utf-8').write(s)
print('changelog ok')
