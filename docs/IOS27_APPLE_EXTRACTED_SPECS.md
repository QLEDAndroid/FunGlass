# Apple iOS 27 Official Extracted Design Specs (from Apple Figma Kit)

Exact values extracted directly from Apple's official **iOS and iPadOS 27** Figma UI Kit exports.

## 1. Exact Colors
- **iOS 27 System Blue**: `#0088FF` (updated from legacy `#007AFF`)
- **iOS 27 Destructive Red**: `#FF383C`
- **Liquid Glass Dark Base Fills**: `#101010`, `#1A1A1A`, `#333333`, `#444444`
- **Liquid Glass Secondary / Muted**: `#3C3C43`, `#4D4D4D`, `#6F6F6F`, `#999999`, `#BFBFBF`
- **Light Surface**: `#F8F8F8` / `#FFFFFF`

## 2. Exact Corner Radii (`rx`)
- **Control Center 1x1 / 2x1 / 2x2 Tiles**: `33dp` (`rx="33"`)
- **Liquid Glass Buttons**: `25dp` (`rx="25"`)
- **Notification Cards**: `23dp`–`26dp` (`rx="23"`, `rx="26"`)
- **Home Indicator**: pill height `5dp` (`rx="4.5"`–`5"`)

## 3. Exact Liquid Glass Blur Layers (SVG `stdDeviation`)
- **Subtle / Inner Specular**: `5`
- **Medium Glass**: `7.5`
- **Deep Control Center / Notification Glass**: `15` (note: keep Android 15 `RenderEffect` <= `16f`–`18f` on Vivo V27 for 60fps smoothness!)

## 4. Bundled 1:1 Extracted Assets in This Pack
- `app/src/main/res/drawable/ios_ic_signal_0..4.xml` — Pixel-exact Apple iOS 27 4-bar cellular vectors extracted straight from `Status and menu bars.svg`
- `app/src/main/res/drawable/ios_ic_wifi_0..4.xml` — Pixel-exact Apple iOS 27 Wi-Fi arc vectors extracted straight from `Status and menu bars.svg`
- `app/src/main/res/drawable/ios_ic_faceid.xml` — Pixel-exact Apple Face ID vector extracted from `Face IDFace ID.svg`
- `apple_ios27_app_icons_webp/ios27_app_icon_01..94.webp` — All 94 real Apple iOS 27 system app icons optimized to `192x192` WebP for Phase 5 built-in apps (`mipmap-xxxhdpi`)
