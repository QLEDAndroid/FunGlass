import io
BT = chr(96)
p = "docs/vivo_v27_findings.md"
s = io.open(p, encoding="utf-8-sig").read()

r1 = "| 1 | 2026-12-06 | " + BT + "app-debug.apk" + BT + " (commit " + BT + "a92b349" + BT + ") | " + BT + "pkill -f com.android.systemui" + BT + " | Module loaded; 80-entry inspector cap hit ~3s after restart; zero SystemUI crashes |"
r2 = "| 2 | 2026-12-06 | " + BT + "app-debug.apk" + BT + " (commit " + BT + "55c974c" + BT + ", pass 2, cap 160) | " + BT + "pkill -f com.android.systemui" + BT + " after Control Center opened | Pass 2 active (" + BT + "Inspector pass=2 attached=true maxEntries=160" + BT + "); 47 unique classes + 24 deep-probe child lines captured; QS tiles fully enumerated; zero SystemUI crashes |"
if r2 not in s:
    s = s.replace(r1, r1 + "\n" + r2)

s = s.replace(
 "| QS tile | _TBD_ | _TBD_ | Not reached before 80-entry cap |",
 "| QS tile | " + BT + "com.vivo.systemuiplugin.systemui.qs.tileimpl.QSTileView" + BT + " + plugin QS classes | see QS section below | Captured in run 2 via Control Center |"
)

qs = [
 "## QS / Control Center Classes (Run 2 - from [INSPECT] View=...)",
 "| Role | Vivo class | View id | Notes |",
 "| :--- | :--- | :--- | :--- |",
 "| QS shade root | " + BT + "com.android.systemui.shade.NotificationsQuickSettingsContainer" + BT + " | " + BT + "notification_container_parent" + BT + " | Wrapper for QS + notifications |",
 "| Quick header | " + BT + "com.vivo.systemuiplugin.android.systemui.qs.QuickStatusBarHeader" + BT + " | " + BT + "header" + BT + " | QS header (top of CC) |",
 "| QQS panel | " + BT + "com.vivo.systemuiplugin.android.systemui.qs.QuickQSPanel" + BT + " | " + BT + "quick_qs_panel" + BT + " | Quick QS panel |",
 "| QQS tile layout | " + BT + "com.vivo.systemuiplugin.android.systemui.qs.paneltile.QQSPanelTileLayout" + BT + " | " + BT + "quick_qs_panel_tile_layout" + BT + " | Container for 4 top tiles |",
 "| QS pager | " + BT + "com.vivo.systemuiplugin.android.systemui.qs.PagedTileLayout" + BT + " | " + BT + "qs_pager" + BT + " | Paged tile layout (swipe pages) |",
 "| Tile page | " + BT + "com.vivo.systemuiplugin.android.systemui.qs.SideLabelTileLayout" + BT + " | " + BT + "tile_page" + BT + " | Side-label tile page |",
 "| Panel tile view | " + BT + "com.vivo.systemuiplugin.android.systemui.qs.paneltile.PanelTileView" + BT + " | no_id | Individual panel tile wrapper |",
 "| Signal tile | " + BT + "com.vivo.systemuiplugin.android.systemui.qs.SignalTileView" + BT + " | " + BT + "vivo_customizer_tile_icon" + BT + " | Signal-bearing tile |",
 "| Alpha tile | " + BT + "com.vivo.systemuiplugin.android.systemui.qs.AlphaControlledSignalTileView" + BT + " | " + BT + "vivo_customizer_tile_icon" + BT + " | Slash-capable signal tile |",
 "| Tile icon | " + BT + "com.vivo.systemuiplugin.android.systemui.qs.tileimpl.QSIconViewImpl" + BT + " | " + BT + "vivo_customizer_tile_icon" + BT + " | QS icon view impl (target for iOS 27 icon swap) |",
 "| Tile base | " + BT + "com.vivo.systemuiplugin.systemui.qs.tileimpl.QSTileBaseView" + BT + " | no_id | Base tile view |",
 "| Tile view | " + BT + "com.vivo.systemuiplugin.systemui.qs.tileimpl.QSTileView" + BT + " | unknown | Concrete tile view |",
 "| Tile label | " + BT + "com.vivo.systemuiplugin.systemui.qs.tileimpl.ButtonRelativeLayout" + BT + " | " + BT + "vivo_panel_tile_label_container" + BT + " | Tile label container |",
 "| Slash icon | " + BT + "com.vivo.systemuiplugin.android.systemui.qs.tileimpl.SlashImageView" + BT + " | no_id | Slash overlay for toggles |",
 "",
]
dp = [
 "## Deep-Probe Children (Run 2 - exact targets for Phase 1)",
 "| Target container | Child class | View id | Drawable class |",
 "| :--- | :--- | :--- | :--- |",
 "| " + BT + "ModernStatusBarMobileView" + BT + " (" + BT + "mobile_combo" + BT + ") | " + BT + "android.widget.ImageView" + BT + " | " + BT + "ims_indicator" + BT + " | none |",
 "| " + BT + "ModernStatusBarMobileView" + BT + " | " + BT + "android.widget.ImageView" + BT + " | " + BT + "mobile_type" + BT + " | none |",
 "| " + BT + "ModernStatusBarMobileView" + BT + " | " + BT + "android.widget.ImageView" + BT + " | " + BT + "mobile_roaming" + BT + " | VectorDrawable |",
 "| " + BT + "ModernStatusBarMobileView" + BT + " | " + BT + "AnimatedImageView" + BT + " | " + BT + "mobile_signal" + BT + " | none (set at draw time) |",
 "| " + BT + "ModernStatusBarMobileView" + BT + " | " + BT + "android.widget.ImageView" + BT + " | " + BT + "mobile_in" + BT + " | VectorDrawable |",
 "| " + BT + "ModernStatusBarMobileView" + BT + " | " + BT + "android.widget.ImageView" + BT + " | " + BT + "mobile_out" + BT + " | VectorDrawable |",
 "| " + BT + "ModernStatusBarMobileView" + BT + " | " + BT + "StatusBarIconView" + BT + " | " + BT + "status_bar_dot" + BT + " | none |",
 "| " + BT + "ModernStatusBarWifiView" + BT + " (" + BT + "wifi_combo" + BT + ") | " + BT + "android.widget.ImageView" + BT + " | " + BT + "wifi_in" + BT + " | VectorDrawable |",
 "| " + BT + "ModernStatusBarWifiView" + BT + " | " + BT + "android.widget.ImageView" + BT + " | " + BT + "wifi_out" + BT + " | VectorDrawable |",
 "| " + BT + "ModernStatusBarWifiView" + BT + " | " + BT + "AlphaOptimizedImageView" + BT + " | " + BT + "wifi_signal" + BT + " | none (set at draw time) |",
 "| " + BT + "ModernStatusBarWifiView" + BT + " | " + BT + "StatusBarIconView" + BT + " | " + BT + "status_bar_dot" + BT + " | none |",
 "| " + BT + "VivoBatteryMeterView" + BT + " (" + BT + "batteryRemainingIcon" + BT + ") | " + BT + "VivoLandBatteryIconView" + BT + " | no_id | VectorDrawable |",
 "| " + BT + "VivoBatteryMeterView" + BT + " | " + BT + "android.widget.ImageView" + BT + " | no_id | VectorDrawable |",
 "",
]
s = s.rstrip() + "\n" + "\n".join(qs) + "\n" + "\n".join(dp)

raw = io.open(".tmp/inspect2.log", encoding="utf-8", errors="ignore").read().rstrip()
s += "\n## Raw [INSPECT] Lines (run 2, deduplicated)\n\n"
s += "\n## Blockers / Follow-Ups From Run 2\n- Wi-Fi/mobile drawable=none at attach time (drawables injected later by pipeline callbacks); need Phase 1 hooks on setImageResource/setDrawable level rather than attach.\n- Battery child views carry no ids (custom inflation) - target by parent VivoBatteryMeterView + child class order.\n- QS tile icons reuse single id vivo_customizer_tile_icon across many tiles - must disambiguate by parent QSTileView instance.\n"
io.open(p, "w", encoding="utf-8", newline="\n").write(s)
print("findings ok", len(s))
