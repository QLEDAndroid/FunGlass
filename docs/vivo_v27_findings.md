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
| 2 | 2026-12-06 | `app-debug.apk` (commit `55c974c`, pass 2, cap 160) | `pkill -f com.android.systemui` after Control Center opened | Pass 2 active (`Inspector pass=2 attached=true maxEntries=160`); 47 unique classes + 24 deep-probe child lines captured; QS tiles fully enumerated; zero SystemUI crashes |
| 3 | 2026-12-06 | `app-debug.apk` (commit `01d13f0`, stable-signature build) | `pkill -f com.android.systemui` then `cmd statusbar expand-settings` / `collapse` | Module reloaded (SystemUI pid 9712); 148 [INSPECT] lines incl. full QS tile tree; zero `[FunGlass] ERROR` lines and zero SystemUI crashes; `adb install -r` verified in-place upgrade over same-signature build |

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
| QS tile | `com.vivo.systemuiplugin.systemui.qs.tileimpl.QSTileView` + plugin QS classes | see QS section below | Captured in run 2 via Control Center |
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
## QS / Control Center Classes (Run 2 - from [INSPECT] View=...)
| Role | Vivo class | View id | Notes |
| :--- | :--- | :--- | :--- |
| QS shade root | `com.android.systemui.shade.NotificationsQuickSettingsContainer` | `notification_container_parent` | Wrapper for QS + notifications |
| Quick header | `com.vivo.systemuiplugin.android.systemui.qs.QuickStatusBarHeader` | `header` | QS header (top of CC) |
| QQS panel | `com.vivo.systemuiplugin.android.systemui.qs.QuickQSPanel` | `quick_qs_panel` | Quick QS panel |
| QQS tile layout | `com.vivo.systemuiplugin.android.systemui.qs.paneltile.QQSPanelTileLayout` | `quick_qs_panel_tile_layout` | Container for 4 top tiles |
| QS pager | `com.vivo.systemuiplugin.android.systemui.qs.PagedTileLayout` | `qs_pager` | Paged tile layout (swipe pages) |
| Tile page | `com.vivo.systemuiplugin.android.systemui.qs.SideLabelTileLayout` | `tile_page` | Side-label tile page |
| Panel tile view | `com.vivo.systemuiplugin.android.systemui.qs.paneltile.PanelTileView` | no_id | Individual panel tile wrapper |
| Signal tile | `com.vivo.systemuiplugin.android.systemui.qs.SignalTileView` | `vivo_customizer_tile_icon` | Signal-bearing tile |
| Alpha tile | `com.vivo.systemuiplugin.android.systemui.qs.AlphaControlledSignalTileView` | `vivo_customizer_tile_icon` | Slash-capable signal tile |
| Tile icon | `com.vivo.systemuiplugin.android.systemui.qs.tileimpl.QSIconViewImpl` | `vivo_customizer_tile_icon` | QS icon view impl (target for iOS 27 icon swap) |
| Tile base | `com.vivo.systemuiplugin.systemui.qs.tileimpl.QSTileBaseView` | no_id | Base tile view |
| Tile view | `com.vivo.systemuiplugin.systemui.qs.tileimpl.QSTileView` | unknown | Concrete tile view |
| Tile label | `com.vivo.systemuiplugin.systemui.qs.tileimpl.ButtonRelativeLayout` | `vivo_panel_tile_label_container` | Tile label container |
| Slash icon | `com.vivo.systemuiplugin.android.systemui.qs.tileimpl.SlashImageView` | no_id | Slash overlay for toggles |

## Deep-Probe Children (Run 2 - exact targets for Phase 1)
| Target container | Child class | View id | Drawable class |
| :--- | :--- | :--- | :--- |
| `ModernStatusBarMobileView` (`mobile_combo`) | `android.widget.ImageView` | `ims_indicator` | none |
| `ModernStatusBarMobileView` | `android.widget.ImageView` | `mobile_type` | none |
| `ModernStatusBarMobileView` | `android.widget.ImageView` | `mobile_roaming` | VectorDrawable |
| `ModernStatusBarMobileView` | `AnimatedImageView` | `mobile_signal` | none (set at draw time) |
| `ModernStatusBarMobileView` | `android.widget.ImageView` | `mobile_in` | VectorDrawable |
| `ModernStatusBarMobileView` | `android.widget.ImageView` | `mobile_out` | VectorDrawable |
| `ModernStatusBarMobileView` | `StatusBarIconView` | `status_bar_dot` | none |
| `ModernStatusBarWifiView` (`wifi_combo`) | `android.widget.ImageView` | `wifi_in` | VectorDrawable |
| `ModernStatusBarWifiView` | `android.widget.ImageView` | `wifi_out` | VectorDrawable |
| `ModernStatusBarWifiView` | `AlphaOptimizedImageView` | `wifi_signal` | none (set at draw time) |
| `ModernStatusBarWifiView` | `StatusBarIconView` | `status_bar_dot` | none |
| `VivoBatteryMeterView` (`batteryRemainingIcon`) | `VivoLandBatteryIconView` | no_id | VectorDrawable |
| `VivoBatteryMeterView` | `android.widget.ImageView` | no_id | VectorDrawable |

## Raw [INSPECT] Lines (run 2, deduplicated)

```
12-06 06:48:09.239 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.shade.NotificationShadeWindowView id=legacy_window_root
12-06 06:48:09.239 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.LightRevealScrim id=light_reveal_scrim
12-06 06:48:09.240 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.shade.NotificationPanelView id=notification_panel
12-06 06:48:09.247 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.keyguard.views.KeyguardHostContainer id=vivo_keyguard_host_container
12-06 06:48:09.247 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.blur.render.SafeBlurRenderView id=vivo_render_view
12-06 06:48:09.247 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.phone.NotificationIconContainer id=clock_notification_icon_container
12-06 06:48:09.248 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.shade.NotificationsQuickSettingsContainer id=notification_container_parent
12-06 06:48:09.248 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.keyguard.KeyguardClockSwitch id=keyguard_clock_container
12-06 06:48:09.248 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.keyguard.KeyguardClockFrame id=lockscreen_clock_view
12-06 06:48:09.293 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.policy.VariableDateView id=date
12-06 06:48:09.294 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.AnimatedImageView id=mobile_signal
12-06 06:48:09.295 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.phone.StatusIconContainer id=statusIcons
12-06 06:48:09.295 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.pipeline.shared.ui.view.SingleBindableStatusBarIconView id=no_id
12-06 06:48:09.296 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.StatusBarIconView id=status_bar_dot
12-06 06:48:09.296 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemui.network.ui.VivoNetworkSpeedView id=no_id
12-06 06:48:09.296 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemui.network.ui.NoPaddingTextView id=networkspeed_num
12-06 06:48:09.297 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.pipeline.mobile.ui.view.ModernStatusBarMobileView id=mobile_combo
12-06 06:48:09.297 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemui.battery.VivoBatteryMeterView id=batteryRemainingIcon
12-06 06:48:09.301 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemui.battery.VivoLandBatteryIconView id=no_id
12-06 06:48:09.301 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout id=notification_stack_scroller
12-06 06:48:09.310 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.stack.MediaContainerView id=no_id
12-06 06:48:09.310 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.EmptyShadeView id=no_id
12-06 06:48:09.310 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.footer.ui.view.FooterView id=no_id
12-06 06:48:09.310 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.AlphaOptimizedFrameLayout id=content
12-06 06:48:09.310 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.row.FooterViewButton id=manage_text
12-06 06:48:09.310 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.NotificationShelf id=notificationShelf
12-06 06:48:09.311 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.row.NotificationBackgroundView id=backgroundNormal
12-06 06:48:09.311 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.FakeShadowView id=fake_shadow
12-06 06:48:09.311 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemui.statusbar.notification.stack.VivoNotificationClearView id=clear_view
12-06 06:48:09.311 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.phone.KeyguardStatusBarView id=keyguard_header
12-06 06:48:09.321 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.phone.userswitcher.StatusBarUserSwitcherContainer id=user_switcher_container
12-06 06:48:09.325 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.phone.TapAgainView id=shade_falsing_tap_again
12-06 06:48:09.325 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.phone.KeyguardBottomAreaView id=keyguard_bottom_area
12-06 06:48:09.325 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.phone.KeyguardIndicationTextView id=keyguard_indication_text
12-06 06:48:09.325 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemui.statusbar.phone.VivoKeyguardScreenShotContainer id=vivo_keyguard_screenshot_container
12-06 06:48:09.325 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.stack.ui.view.SharedNotificationContainer id=shared_notification_container
12-06 06:48:09.363 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.window.StatusBarWindowView id=no_id
12-06 06:48:09.754 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.container.KeyguardViewContainer id=vivo_keyguard_view_container
12-06 06:48:09.755 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.wallpaper.KeyguardWallpaperContainer id=vivo_keyguard_view_wallpaper
12-06 06:48:10.034 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.legacy.keyguard.views.keyguardstyleos5.KeyguardOsView id=keyguard_os5
12-06 06:48:10.038 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.magazine.MagazineTouchDispatcher id=no_id
12-06 06:48:10.038 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.legacy.keyguard.views.widgets.LoggableRelativeLayout id=main_content
12-06 06:48:10.038 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.time.TimeView id=custom_time
12-06 06:48:10.039 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.time.VivoNotAdjustFontWeightTextView id=date_tv
12-06 06:48:10.039 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.widget.info.InfoWidgetContainer id=ic_info_widget
12-06 06:48:10.040 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.charge.widget.ChargeEntranceView id=vivo_keyguard_charge_entrance
12-06 06:48:10.041 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.tools.QuickToolView id=tools_view
12-06 06:48:10.041 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.util.ShortcutIcon id=left_shortcut
12-06 06:48:10.042 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.legacy.keyguard.views.bottom.BottomWidgetView id=keyguard_widgets_view
12-06 06:48:10.042 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.livewallpaper.behavior.VivoKeyguardStepView id=step_widget_view
12-06 06:48:10.042 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.livewallpaper.behavior.widget.VivoKeyguardStepProgressView id=progress_bg
12-06 06:48:10.043 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.livewallpaper.behavior.widget.ScrollingNumbersView id=step_count
12-06 06:48:10.043 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.theme.view.VivoSmartUnlockView id=vivo_smart_unlock_container
12-06 06:48:10.045 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.theme.view.PasswordUnlockView id=vivo_password_unlock_icon_container
12-06 06:48:10.145 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.phone.PhoneStatusBarView id=status_bar
12-06 06:48:10.147 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.HeadsUpStatusBarView id=heads_up_status_bar_view
12-06 06:48:10.147 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.policy.Clock id=clock
12-06 06:48:10.151 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.chips.ui.view.ChipBackgroundContainer id=ongoing_activity_chip_background
12-06 06:48:10.151 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.chips.ui.view.ChipChronometer id=ongoing_activity_chip_time
12-06 06:48:10.251 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.wallpaper.BackingWallpaperSurfaceView id=vivo_backing_wallpaper_surface_view
12-06 06:48:10.294 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.navigationbar.gestural.QuickswitchOrientedNavHandle id=secondary_home_handle
12-06 06:48:10.571 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.bouncer.TierKeyguardPINView id=vivo_tier_keyguard_pin_view
12-06 06:48:10.576 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.bouncer.VivoNumPadKey id=VivoPinkey1
12-06 06:48:10.793 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.magazine.classloader.MagazineHostView id=magazine_host_view
12-06 06:48:10.849 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.magazine.classloader.wallpaper.SecondWallpaper id=unknown
12-06 06:48:10.849 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.magazine.pager.view.wallpaper.EllipsizeWithBackgroundTextView id=wallpaper_info_description
12-06 06:48:10.850 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.ad.overseas.nativead.view.VivoNativeAdView id=wallpaper_ad_container
12-06 06:48:10.850 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.ad.overseas.nativead.view.VivoNativeAdContainer id=vivo_magazine_native_ad_view
12-06 06:48:10.850 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.magazine.ad.vivo.DownloadApkView id=wallpaper_ad_progress_bar
12-06 06:48:10.850 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.magazine.pager.view.wallpaper.TiktokBrandBigCardItemView id=unknown
12-06 06:48:10.851 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.magazine.pager.view.wallpaper.RankingKeywordItemView id=first_ranking_item_view
12-06 06:48:10.851 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.magazine.wallpaperplugin.WallpaperPlugin id=unknown
12-06 06:48:10.851 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.magazine.wallpaperplugin.WallpaperPluginMeasure id=no_id
12-06 06:48:10.851 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.magazine.view.PreviewTitleBar id=preview_title_bar
12-06 06:48:10.852 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.magazine.classloader.wallpaper.Wallpaper id=unknown
12-06 06:48:10.852 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.magazine.classloader.description.DescriptionContainer id=description_container
12-06 06:48:10.877 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.magazine.classloader.entrance.PreviewEntranceContainer id=no_id
12-06 06:48:10.896 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.widget.info.none.NoneWidget id=no_id
12-06 06:48:10.977 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.keyguard.theme.view.FingerIndicatorView id=no_id
12-06 06:48:11.517 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.pipeline.wifi.ui.view.ModernStatusBarWifiView id=wifi_combo
12-06 06:48:11.517 22557 22557 I VectorLegacyBridge: [FunGlass] [INSPECT] Reached 80 classes; inspector paused for zero overhead.
12-06 07:10:07.142  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.shade.NotificationShadeWindowView id=legacy_window_root drawable=none
12-06 07:10:07.143  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.shade.NotificationPanelView id=notification_panel drawable=none
12-06 07:10:07.151  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.phone.NotificationIconContainer id=clock_notification_icon_container drawable=none
12-06 07:10:07.151  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.shade.NotificationsQuickSettingsContainer id=notification_container_parent drawable=none
12-06 07:10:07.200  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarMobileView role=self view=com.android.systemui.statusbar.pipeline.mobile.ui.view.ModernStatusBarMobileView id=mobile_combo drawable=none
12-06 07:10:07.200  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarMobileView role=child view=android.widget.ImageView id=ims_indicator drawable=none
12-06 07:10:07.200  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarMobileView role=child view=android.widget.ImageView id=mobile_type drawable=none
12-06 07:10:07.200  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarMobileView role=child view=android.widget.ImageView id=mobile_roaming drawable=android.graphics.drawable.VectorDrawable
12-06 07:10:07.200  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarMobileView role=child view=com.android.systemui.statusbar.AnimatedImageView id=mobile_signal drawable=none
12-06 07:10:07.200  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarMobileView role=child view=android.widget.ImageView id=mobile_in drawable=android.graphics.drawable.VectorDrawable
12-06 07:10:07.200  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarMobileView role=child view=android.widget.ImageView id=mobile_out drawable=android.graphics.drawable.VectorDrawable
12-06 07:10:07.200  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarMobileView role=child view=com.android.systemui.statusbar.StatusBarIconView id=status_bar_dot drawable=none
12-06 07:10:07.200  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.pipeline.mobile.ui.view.ModernStatusBarMobileView id=mobile_combo drawable=none
12-06 07:10:07.200  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarMobileView role=late view=android.widget.ImageView id=ims_indicator drawable=none
12-06 07:10:07.200  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarMobileView role=late view=android.widget.ImageView id=mobile_type drawable=none
12-06 07:10:07.201  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarMobileView role=late view=android.widget.ImageView id=mobile_roaming drawable=android.graphics.drawable.VectorDrawable
12-06 07:10:07.201  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarMobileView role=late view=com.android.systemui.statusbar.AnimatedImageView id=mobile_signal drawable=none
12-06 07:10:07.201  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarMobileView role=late view=android.widget.ImageView id=mobile_in drawable=android.graphics.drawable.VectorDrawable
12-06 07:10:07.201  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarMobileView role=late view=android.widget.ImageView id=mobile_out drawable=android.graphics.drawable.VectorDrawable
12-06 07:10:07.201  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarMobileView role=late view=com.android.systemui.statusbar.StatusBarIconView id=status_bar_dot drawable=none
12-06 07:10:07.201  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=VivoBatteryMeterView role=self view=com.vivo.systemui.battery.VivoBatteryMeterView id=batteryRemainingIcon drawable=none
12-06 07:10:07.201  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=VivoBatteryMeterView role=child view=com.vivo.systemui.battery.VivoLandBatteryIconView id=no_id drawable=android.graphics.drawable.VectorDrawable
12-06 07:10:07.201  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemui.battery.VivoBatteryMeterView id=batteryRemainingIcon drawable=none
12-06 07:10:07.205  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemui.battery.VivoLandBatteryIconView id=no_id drawable=android.graphics.drawable.VectorDrawable
12-06 07:10:07.205  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=VivoBatteryMeterView role=late view=android.widget.ImageView id=no_id drawable=android.graphics.drawable.VectorDrawable
12-06 07:10:07.205  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.stack.NotificationStackScrollLayout id=notification_stack_scroller drawable=none
12-06 07:10:07.214  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.stack.MediaContainerView id=no_id drawable=none
12-06 07:10:07.214  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.footer.ui.view.FooterView id=no_id drawable=none
12-06 07:10:07.215  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.row.FooterViewButton id=manage_text drawable=none
12-06 07:10:07.215  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.NotificationShelf id=notificationShelf drawable=none
12-06 07:10:07.215  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.row.NotificationBackgroundView id=backgroundNormal drawable=none
12-06 07:10:07.215  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.FakeShadowView id=fake_shadow drawable=none
12-06 07:10:07.215  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemui.statusbar.notification.stack.VivoNotificationClearView id=clear_view drawable=none
12-06 07:10:07.230  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.stack.ui.view.SharedNotificationContainer id=shared_notification_container drawable=none
12-06 07:10:08.046  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.navigationbar.gestural.QuickswitchOrientedNavHandle id=secondary_home_handle drawable=none
12-06 07:10:09.407  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarWifiView role=self view=com.android.systemui.statusbar.pipeline.wifi.ui.view.ModernStatusBarWifiView id=wifi_combo drawable=none
12-06 07:10:09.407  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarWifiView role=child view=android.widget.ImageView id=wifi_in drawable=android.graphics.drawable.VectorDrawable
12-06 07:10:09.407  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarWifiView role=child view=android.widget.ImageView id=wifi_out drawable=android.graphics.drawable.VectorDrawable
12-06 07:10:09.407  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarWifiView role=child view=com.android.systemui.statusbar.AlphaOptimizedImageView id=wifi_signal drawable=none
12-06 07:10:09.407  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarWifiView role=child view=com.android.systemui.statusbar.StatusBarIconView id=status_bar_dot drawable=none
12-06 07:10:09.407  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.pipeline.wifi.ui.view.ModernStatusBarWifiView id=wifi_combo drawable=none
12-06 07:10:09.407  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarWifiView role=late view=android.widget.ImageView id=wifi_in drawable=android.graphics.drawable.VectorDrawable
12-06 07:10:09.407  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarWifiView role=late view=android.widget.ImageView id=wifi_out drawable=android.graphics.drawable.VectorDrawable
12-06 07:10:09.407  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarWifiView role=late view=com.android.systemui.statusbar.AlphaOptimizedImageView id=wifi_signal drawable=none
12-06 07:10:09.408  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] Child=ModernStatusBarWifiView role=late view=com.android.systemui.statusbar.StatusBarIconView id=status_bar_dot drawable=none
12-06 07:10:09.897  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.android.systemui.qs.QuickStatusBarHeader id=header drawable=none
12-06 07:10:09.900  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.android.systemui.qs.paneltile.QQSPanelTileLayout id=quick_qs_panel_tile_layout drawable=none
12-06 07:10:09.900  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.android.systemui.qs.QuickQSPanel id=quick_qs_panel drawable=none
12-06 07:10:09.938  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.android.systemui.qs.PagedTileLayout id=qs_pager drawable=none
12-06 07:10:09.938  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.media.controls.ui.view.MediaScrollView id=media_carousel_scroller drawable=none
12-06 07:10:09.948  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.android.systemui.qs.QuickQSPanel$HeaderTileLayout id=no_id drawable=none
12-06 07:10:10.092  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.android.systemui.qs.SideLabelTileLayout id=tile_page drawable=none
12-06 07:10:10.372  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.android.systemui.qs.paneltile.PanelTileView id=no_id drawable=none
12-06 07:10:10.372  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.android.systemui.qs.AlphaControlledSignalTileView id=vivo_customizer_tile_icon drawable=none
12-06 07:10:10.372  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.android.systemui.qs.AlphaControlledSignalTileView$AlphaControlledSlashImageView id=no_id drawable=none
12-06 07:10:10.372  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.systemui.qs.tileimpl.ButtonRelativeLayout id=vivo_panel_tile_label_container drawable=none
12-06 07:10:10.377  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.android.systemui.qs.SignalTileView id=vivo_customizer_tile_icon drawable=none
12-06 07:10:10.377  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.android.systemui.qs.tileimpl.SlashImageView id=no_id drawable=none
12-06 07:10:10.378  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.systemui.qs.tileimpl.QSTileBaseView id=no_id drawable=none
12-06 07:10:10.378  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.android.systemui.qs.tileimpl.QSIconViewImpl id=vivo_customizer_tile_icon drawable=none
12-06 07:10:10.604  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.row.ExpandableNotificationRow id=expandableNotificationRow drawable=none
12-06 07:10:10.607  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.row.NotificationContentView id=expanded drawable=none
12-06 07:10:10.607  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=android.view.NotificationHeaderView id=notification_header drawable=none
12-06 07:10:10.607  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=android.view.NotificationTopLineView id=notification_top_line drawable=none
12-06 07:10:10.610  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.internal.widget.NotificationOptimizedLinearLayout id=header_button_container drawable=none
12-06 07:10:10.610  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.internal.widget.NotificationExpandButton id=expand_button drawable=none
12-06 07:10:10.610  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.row.PrecomputedImageFloatingTextView id=text drawable=none
12-06 07:10:10.611  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.internal.widget.NotificationActionListLayout id=actions drawable=none
12-06 07:10:10.630  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemuiplugin.systemui.qs.tileimpl.QSTileView id=unknown drawable=none
12-06 07:10:11.147  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.stack.NotificationChildrenContainer id=notification_children_container drawable=none
12-06 07:10:11.151  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.vivo.systemui.statusbar.notification.row.VivoNotificationDivider id=notification_more_divider drawable=none
12-06 07:10:11.173  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.row.HybridConversationNotificationView id=no_id drawable=none
12-06 07:10:12.227  3019  3019 I VectorLegacyBridge: [FunGlass] [INSPECT] View=com.android.systemui.statusbar.notification.row.HybridNotificationView id=no_id drawable=none
```

## Blockers / Follow-Ups From Run 2
- Wi-Fi/mobile drawable=none at attach time (drawables injected later by pipeline callbacks); need Phase 1 hooks on setImageResource/setDrawable level rather than attach.
- Battery child views carry no ids (custom inflation) - target by parent VivoBatteryMeterView + child class order.
- QS tile icons reuse single id vivo_customizer_tile_icon across many tiles - must disambiguate by parent QSTileView instance.
