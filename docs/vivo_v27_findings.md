# Vivo V27 5G - Funtouch OS 15 Live SystemUI Findings (Phase 0)

Read-only discovery captured from `SystemUiInspectorHook` via Vector -> Log /
`adb logcat -d -s VectorLegacyBridge`. Every row below comes from an actual
`[FunGlass] [INSPECT]` line from the device.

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
| 1 | 2026-12-06 | `app-debug.apk` (commit `a92b349`) | `pkill -f com.android.systemui` | Module loaded; 80-entry inspector cap hit ~3s after restart; zero SystemUI crashes |

## Captured Classes (from `[INSPECT] View=...`)
| Role | Vivo class | View id | Notes |
| :--- | :--- | :--- | :--- |
| Status bar root | `com.android.systemui.statusbar.phone.PhoneStatusBarView` | `status_bar` | PhoneStatusBarView confirmed |
| Status icon container | `com.android.systemui.statusbar.phone.StatusIconContainer` | `statusIcons` | Parent for system icons |
| Clock | `com.android.systemui.statusbar.policy.Clock` | `clock` | AOSP class retained by Vivo |
| Battery / pill | `com.vivo.systemui.battery.VivoBatteryMeterView` | `batteryRemainingIcon` | OEM battery view; also `VivoLandBatteryIconView` (no id) |
| Cellular signal | `com.android.systemui.statusbar.pipeline.mobile.ui.view.ModernStatusBarMobileView` | `mobile_combo` | Pipeline mobile combo |
| Cellular icon | `com.android.systemui.statusbar.AnimatedImageView` | `mobile_signal` | Legacy animated signal view |
| Wi-Fi | `com.android.systemui.statusbar.pipeline.wifi.ui.view.ModernStatusBarWifiView` | `wifi_combo` | Pipeline Wi-Fi combo |
| Network speed | `com.vivo.systemui.network.ui.VivoNetworkSpeedView` | `no_id` | Vivo net-speed text (`networkspeed_num`) |
| QS tile | _TBD_ | _TBD_ | Not reached before 80-entry cap |
| Notification card | `com.android.systemui.statusbar.notification.row.NotificationBackgroundView` | `backgroundNormal` | Card background |
| Notification stack | `com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout` | `notification_stack_scroller` | Shade scroll container |
| Notification shelf | `com.android.systemui.statusbar.NotificationShelf` | `notificationShelf` | Shelf container |
| Shade root | `com.android.systemui.shade.NotificationShadeWindowView` | `legacy_window_root` | Shade window |
| Notification panel | `com.android.systemui.shade.NotificationPanelView` | `notification_panel` | Panel container |
| Volume/blur surface | `com.vivo.blur.render.SafeBlurRenderView` | `vivo_render_view` | Vivo blur render node; reuse for Liquid Glass if safe |

## Blockers / Follow-Ups From Run 1
- Inspector paused at **80 classes** on lockscreen keyguard/magazine views before QS tiles were attached.
- Battery internals (icon/percent text children) and Wi-Fi/cellular drawables not yet enumerated.
- Second pass needed: raise cap temporarily to **160** or tighten keyword filter to `qstile|quick|battery|wifi|mobile|signal` and re-run after opening Control Center.

## Captured Drawable Resource Names (`pm path` / resource dump)
| Semantic | Expected AOSP name | Confirmed Vivo name |
| :--- | :--- | :--- |
| Wi-Fi 0..4 | `stat_sys_wifi_signal_0..4` | _pending (not in logcat)_ |
| Cellular 0..4 | `stat_sys_signal_0..4` | _pending (not in logcat)_ |
| Alarm | `stat_sys_alarm` | _pending_ |
| DND | `stat_sys_dnd` | _pending_ |
| Bluetooth | `stat_sys_data_bluetooth` | _pending_ |

## Raw `[INSPECT]` Lines (run 1)
```text
View=com.android.systemui.shade.NotificationShadeWindowView id=legacy_window_root
View=com.android.systemui.statusbar.LightRevealScrim id=light_reveal_scrim
View=com.android.systemui.shade.NotificationPanelView id=notification_panel
View=com.vivo.keyguard.views.KeyguardHostContainer id=vivo_keyguard_host_container
View=com.vivo.blur.render.SafeBlurRenderView id=vivo_render_view
View=com.android.systemui.statusbar.phone.NotificationIconContainer id=clock_notification_icon_container
View=com.android.systemui.shade.NotificationsQuickSettingsContainer id=notification_container_parent
View=com.android.keyguard.KeyguardClockSwitch id=keyguard_clock_container
View=com.android.keyguard.KeyguardClockFrame id=lockscreen_clock_view
View=com.android.systemui.statusbar.policy.VariableDateView id=date
View=com.android.systemui.statusbar.AnimatedImageView id=mobile_signal
View=com.android.systemui.statusbar.phone.StatusIconContainer id=statusIcons
View=com.android.systemui.statusbar.pipeline.shared.ui.view.SingleBindableStatusBarIconView id=no_id
View=com.android.systemui.statusbar.StatusBarIconView id=status_bar_dot
View=com.vivo.systemui.network.ui.VivoNetworkSpeedView id=no_id
View=com.vivo.systemui.network.ui.NoPaddingTextView id=networkspeed_num
View=com.android.systemui.statusbar.pipeline.mobile.ui.view.ModernStatusBarMobileView id=mobile_combo
View=com.vivo.systemui.battery.VivoBatteryMeterView id=batteryRemainingIcon
View=com.vivo.systemui.battery.VivoLandBatteryIconView id=no_id
View=com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout id=notification_stack_scroller
View=com.android.systemui.statusbar.notification.stack.MediaContainerView id=no_id
View=com.android.systemui.statusbar.EmptyShadeView id=no_id
View=com.android.systemui.statusbar.notification.footer.ui.view.FooterView id=no_id
View=com.android.systemui.statusbar.AlphaOptimizedFrameLayout id=content
View=com.android.systemui.statusbar.notification.row.FooterViewButton id=manage_text
View=com.android.systemui.statusbar.NotificationShelf id=notificationShelf
View=com.android.systemui.statusbar.notification.row.NotificationBackgroundView id=backgroundNormal
View=com.android.systemui.statusbar.notification.FakeShadowView id=fake_shadow
View=com.vivo.systemui.statusbar.notification.stack.VivoNotificationClearView id=clear_view
View=com.android.systemui.statusbar.phone.KeyguardStatusBarView id=keyguard_header
View=com.android.systemui.statusbar.phone.userswitcher.StatusBarUserSwitcherContainer id=user_switcher_container
View=com.android.systemui.statusbar.phone.TapAgainView id=shade_falsing_tap_again
View=com.android.systemui.statusbar.phone.KeyguardBottomAreaView id=keyguard_bottom_area
View=com.android.systemui.statusbar.phone.KeyguardIndicationTextView id=keyguard_indication_text
View=com.vivo.systemui.statusbar.phone.VivoKeyguardScreenShotContainer id=vivo_keyguard_screenshot_container
View=com.android.systemui.statusbar.notification.stack.ui.view.SharedNotificationContainer id=shared_notification_container
View=com.android.systemui.statusbar.window.StatusBarWindowView id=no_id
View=com.vivo.systemuiplugin.keyguard.container.KeyguardViewContainer id=vivo_keyguard_view_container
View=com.vivo.systemuiplugin.keyguard.wallpaper.KeyguardWallpaperContainer id=vivo_keyguard_view_wallpaper
View=com.vivo.systemuiplugin.keyguard.legacy.keyguard.views.keyguardstyleos5.KeyguardOsView id=keyguard_os5
View=com.vivo.magazine.MagazineTouchDispatcher id=no_id
View=com.vivo.systemuiplugin.keyguard.legacy.keyguard.views.widgets.LoggableRelativeLayout id=main_content
View=com.vivo.systemuiplugin.keyguard.time.TimeView id=custom_time
View=com.vivo.systemuiplugin.keyguard.time.VivoNotAdjustFontWeightTextView id=date_tv
View=com.vivo.systemuiplugin.keyguard.widget.info.InfoWidgetContainer id=ic_info_widget
View=com.vivo.systemuiplugin.keyguard.charge.widget.ChargeEntranceView id=vivo_keyguard_charge_entrance
View=com.vivo.systemuiplugin.keyguard.tools.QuickToolView id=tools_view
View=com.vivo.systemuiplugin.keyguard.util.ShortcutIcon id=left_shortcut
View=com.vivo.systemuiplugin.keyguard.legacy.keyguard.views.bottom.BottomWidgetView id=keyguard_widgets_view
View=com.vivo.systemuiplugin.keyguard.livewallpaper.behavior.VivoKeyguardStepView id=step_widget_view
View=com.vivo.systemuiplugin.keyguard.livewallpaper.behavior.widget.VivoKeyguardStepProgressView id=progress_bg
View=com.vivo.systemuiplugin.keyguard.livewallpaper.behavior.widget.ScrollingNumbersView id=step_count
View=com.vivo.systemuiplugin.keyguard.theme.view.VivoSmartUnlockView id=vivo_smart_unlock_container
View=com.vivo.systemuiplugin.keyguard.theme.view.PasswordUnlockView id=vivo_password_unlock_icon_container
View=com.android.systemui.statusbar.phone.PhoneStatusBarView id=status_bar
View=com.android.systemui.statusbar.HeadsUpStatusBarView id=heads_up_status_bar_view
View=com.android.systemui.statusbar.policy.Clock id=clock
View=com.android.systemui.statusbar.chips.ui.view.ChipBackgroundContainer id=ongoing_activity_chip_background
View=com.android.systemui.statusbar.chips.ui.view.ChipChronometer id=ongoing_activity_chip_time
View=com.vivo.systemuiplugin.keyguard.wallpaper.BackingWallpaperSurfaceView id=vivo_backing_wallpaper_surface_view
View=com.android.systemui.navigationbar.gestural.QuickswitchOrientedNavHandle id=secondary_home_handle
View=com.vivo.bouncer.TierKeyguardPINView id=vivo_tier_keyguard_pin_view
View=com.vivo.bouncer.VivoNumPadKey id=VivoPinkey1
View=com.vivo.magazine.classloader.MagazineHostView id=magazine_host_view
View=com.vivo.magazine.classloader.wallpaper.SecondWallpaper id=unknown
View=com.vivo.magazine.pager.view.wallpaper.EllipsizeWithBackgroundTextView id=wallpaper_info_description
View=com.vivo.ad.overseas.nativead.view.VivoNativeAdView id=wallpaper_ad_container
View=com.vivo.ad.overseas.nativead.view.VivoNativeAdContainer id=vivo_magazine_native_ad_view
View=com.vivo.magazine.ad.vivo.DownloadApkView id=wallpaper_ad_progress_bar
View=com.vivo.magazine.pager.view.wallpaper.TiktokBrandBigCardItemView id=unknown
View=com.vivo.magazine.pager.view.wallpaper.RankingKeywordItemView id=first_ranking_item_view
View=com.vivo.magazine.wallpaperplugin.WallpaperPlugin id=unknown
View=com.vivo.magazine.wallpaperplugin.WallpaperPluginMeasure id=no_id
View=com.vivo.magazine.view.PreviewTitleBar id=preview_title_bar
View=com.vivo.magazine.classloader.wallpaper.Wallpaper id=unknown
View=com.vivo.magazine.classloader.description.DescriptionContainer id=description_container
View=com.vivo.magazine.classloader.entrance.PreviewEntranceContainer id=no_id
View=com.vivo.systemuiplugin.keyguard.widget.info.none.NoneWidget id=no_id
View=com.vivo.systemuiplugin.keyguard.theme.view.FingerIndicatorView id=no_id
View=com.android.systemui.statusbar.pipeline.wifi.ui.view.ModernStatusBarWifiView id=wifi_combo
```

## Action Items Derived From Findings
- [x] Confirm module loads in `com.android.systemui`: `[FunGlass] Inspector attached=true maxEntries=80`.
- [x] Confirm status bar root, clock, battery, cellular, and Wi-Fi classes.
- [ ] Run second inspector pass with tightened filter to capture QS tile classes.
- [ ] Confirm drawable resource names before widening `replaceAll` lists in `StatusBarIconsHook`.
- [ ] Re-check Vector log for SystemUI crashes for 24h after each hook change.
