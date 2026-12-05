# Vivo V27 5G — Funtouch OS 15 Live SystemUI Findings (Phase 0)

Read-only discovery captured from `SystemUiInspectorHook` via Vector -> Log /
`adb logcat -s LSPosed-Bridge`. Nothing here is guessed; every row must come from an
actual `[FunGlass] [INSPECT]` line before Phase 1/2 hooks are written.

## Device Under Test
| Field | Value |
| :--- | :--- |
| Model | vivo V2231 (Vivo V27 5G) |
| SoC | MediaTek Dimensity 7200 (MT6886) |
| ROM | Funtouch OS 15 / Android 15 / API 35 |
| Build | `PD2269JF_EX_A_15.2.22.0.W20` |
| Root | RootMyVivo (temp root) + ReSukiSU |
| Xposed | Vector 2.2 (API 102) on Zygisk Next 1.5.3 |
| Module | `dev.funglass.xposed` (`FunGlass`) |

## Discovery Run Log
| # | Date | APK | Reload method | Result |
| :--- | :--- | :--- | :--- | :--- |
| 1 | _pending_ | `app-debug.apk` (commit `ce44143`) | `pkill -f com.android.systemui` | _not yet run_ |

## Captured Classes (from `[INSPECT] View=...`)
| Role | Vivo class | View id | Notes |
| :--- | :--- | :--- | :--- |
| Status bar root | _TBD_ | _TBD_ | |
| Clock | _TBD_ | _TBD_ | |
| Battery / pill | _TBD_ | _TBD_ | |
| Cellular signal | _TBD_ | _TBD_ | |
| Wi-Fi | _TBD_ | _TBD_ | |
| QS tile | _TBD_ | _TBD_ | |
| Notification card | _TBD_ | _TBD_ | |

## Captured Drawable Resource Names (`pm path` / resource dump)
| Semantic | Expected AOSP name | Confirmed Vivo name |
| :--- | :--- | :--- |
| Wi-Fi 0..4 | `stat_sys_wifi_signal_0..4` | _TBD_ |
| Cellular 0..4 | `stat_sys_signal_0..4` | _TBD_ |
| Alarm | `stat_sys_alarm` | _TBD_ |
| DND | `stat_sys_dnd` | _TBD_ |
| Bluetooth | `stat_sys_data_bluetooth` | _TBD_ |

## Raw `[INSPECT]` Lines
```text
(paste verbatim logcat output here)
```

## Action Items Derived From Findings
- [ ] Confirm exact class names before editing `StatusBarIconsHook` / `LiquidGlassHook`.
- [ ] Confirm drawable resource names before widening `replaceAll` name lists.
- [ ] Re-check zero SystemUI crashes in Vector log for 24h after each hook change.