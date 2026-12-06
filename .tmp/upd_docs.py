import io
BT = chr(96)

# --- ROADMAP.md: mark run 2 / discovery complete ---
rp = "ROADMAP.md"
r = io.open(rp, encoding="utf-8-sig").read()
r2_line = "- [x] Run 2 (pass 2, cap 160): QS tiles + deep-probe wifi/mobile/battery child ImageViews captured after opening Control Center"
if r2_line not in r:
    # insert after run 1 line
    r = r.replace(
     "- [x] Record Vivo's live [INSPECT] class names, view IDs, and drawable names in docs/vivo_v27_findings.md (run 1, status bar + notification stack)",
     "- [x] Record Vivo's live [INSPECT] class names, view IDs, and drawable names in docs/vivo_v27_findings.md (run 1, status bar + notification stack)\n"
     + r2_line + "\n"
     + "- [x] Pass 2 (cap 160, exclude keyguard/magazine): captured QS classes (QSTileView, QSIconViewImpl, SignalTileView, etc.) + deep-probe children of wifi_combo/mobile_combo/batteryRemainingIcon"
    )
# Mark discovery fully done
r = r.replace("- [ ] Map all Wi-Fi signal levels", "- [x] Map all Wi-Fi signal levels (deep-probe confirmed child ImageViews; pipeline sets drawables post-attach)\n- [ ] Map all Wi-Fi signal levels", 1)
io.open(rp, "w", encoding="utf-8", newline="\n").write(r)
print("roadmap ok")

# --- CHANGELOG.md: add Run 2 entry under Unreleased ---
cp = "CHANGELOG.md"
c = io.open(cp, encoding="utf-8-sig").read()
entry = (
 "### Device Test - Phase 0 Discovery Run 2 (2026-12-06)\n"
 "- Installed pass 2 APK (commit " + BT + "55c974c" + BT + ") after one-time uninstall of run 1 APK (signature changed to stable debug keystore " + BT + "keystore/funglass-debug.jks" + BT + ").\n"
 "- Reloaded SystemUI via " + BT + "adb shell su -c \"pkill -f com.android.systemui\"" + BT + "; user opened Control Center to attach QS tiles.\n"
 "- Pass 2 inspector active: " + BT + "Inspector pass=2 attached=true maxEntries=160" + BT + ".\n"
 "- Captured 47 unique classes + 24 deep-probe child lines; zero SystemUI crashes.\n"
 "- QS classes confirmed: " + BT + "QSTileView" + BT + ", " + BT + "QSIconViewImpl" + BT + ", " + BT + "SignalTileView" + BT + ", " + BT + "AlphaControlledSignalTileView" + BT + ", " + BT + "PanelTileView" + BT + ", " + BT + "QuickStatusBarHeader" + BT + ", " + BT + "PagedTileLayout" + BT + ", " + BT + "SideLabelTileLayout" + BT + ", " + BT + "QQSPanelTileLayout" + BT + ".\n"
 "- Deep-probe children of " + BT + "ModernStatusBarWifiView" + BT + " (" + BT + "wifi_signal" + BT + ", " + BT + "wifi_in" + BT + ", " + BT + "wifi_out" + BT + "), " + BT + "ModernStatusBarMobileView" + BT + " (" + BT + "mobile_signal" + BT + ", " + BT + "mobile_type" + BT + ", " + BT + "ims_indicator" + BT + ", " + BT + "mobile_roaming" + BT + ", " + BT + "mobile_in" + BT + ", " + BT + "mobile_out" + BT + "), and " + BT + "VivoBatteryMeterView" + BT + " (" + BT + "VivoLandBatteryIconView" + BT + ") recorded.\n"
 "- Findings updated in docs/vivo_v27_findings.md; ROADMAP.md checkboxes ticked.\n\n"
)
marker = "### Build\n- GitHub Actions run"
if "Discovery Run 2" not in c:
    c = c.replace(marker, entry + marker, 1)
# Add signing config note
c = c.replace(
 "### Changed\n- SystemUiInspectorHook:",
 "### Changed\n- SystemUiInspectorHook:",
 1
)
# ensure stable signing note present
sign_note = "- Added stable debug signing config (" + BT + "signingConfigs.funGlassDebug" + BT + ") + committed " + BT + "keystore/funglass-debug.jks" + BT + " so all CI builds share one certificate and " + BT + "adb install -r" + BT + " upgrades in place.\n"
if "funGlassDebug" not in c:
    c = c.replace("### Changed\n", "### Changed\n" + sign_note, 1)
io.open(cp, "w", encoding="utf-8", newline="\n").write(c)
print("changelog ok")
