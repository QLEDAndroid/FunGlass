# iOS 27 Liquid Glass UI Kit Specification (1:1 Port Reference)

Single source of truth for replicating iOS 26/27 **Liquid Glass** proportions, typography, colors, and icon geometry on **Vivo V27 5G (Funtouch OS 15, Android 15)** while staying lightweight.

## 1. Color Palette (Dark & Light)
| Token | Dark Mode (Default) | Light Mode | Usage |
| :--- | :--- | :--- | :--- |
| `GLASS_BG_INACTIVE` | `#731C1C1E` (45% alpha) | `#A6F2F2F7` (65% alpha) | Inactive QS tiles, glass cards |
| `GLASS_BG_ACTIVE_BLUE` | `#CC0A84FF` (80% alpha) | `#E6007AFF` (90% alpha) | Active Wi-Fi / Bluetooth / Focus tiles |
| `GLASS_BG_ACTIVE_GREEN` | `#CC30D158` (80% alpha) | `#E634C759` (90% alpha) | Active Cellular / Charging / Hotspot |
| `GLASS_RIM_TOP` | `#59FFFFFF` (35% alpha) | `#B3FFFFFF` (70% alpha) | 1dp top specular liquid-glass highlight |
| `GLASS_RIM_BOTTOM` | `#14FFFFFF` (8% alpha) | `#33FFFFFF` (20% alpha) | Bottom rim fade |
| `SURFACE_OLED` | `#FF000000` | `#FFFFFFFF` | Base OLED dark / crisp light surface |
| `LABEL_PRIMARY` | `#FFFFFFFF` | `#FF000000` | Primary titles, clock, active labels |
| `LABEL_SECONDARY` | `#FF8E8E93` | `#FF6C6C70` | Subtitles, timestamps |
| `BATTERY_LOW_POWER` | `#FFFF9F0A` | `#FFFFCC00` | Battery saver yellow/amber |
| `BATTERY_CRITICAL` | `#FFFF453A` | `#FFFF3B30` | Battery <= 20% red |

## 2. Corner Radii & Spacing
- **QS Square / Pill Tile**: `24dp`–`26dp` corner radius (`100dp` for circular toggles)
- **Brightness & Volume Sliders**: `28dp` full-pill vertical/horizontal track
- **Notification Cards**: `22dp` corner radius, `12dp` horizontal inset, `8dp` vertical gap
- **Homescreen Dock Pill**: `32dp` corner radius, `14dp` bottom margin
- **Lockscreen Shortcuts (Flashlight / Camera)**: `50dp` circle (`100dp` radius)

## 3. Status Bar 1:1 Geometry
- **Left Cluster**: Bold San Francisco clock (`15sp`, tight tracking `-0.02em`, `16dp` start padding).
- **Right Cluster Order**: `Cellular Signal (4 bars)` -> `Network Type (5G/LTE) or Wi-Fi` -> `Battery Pill`.
- **Icon Dimensions & Gaps**:
  - Cellular bars: `18dp x 12dp`, 4 rounded ascending bars (`2.4dp` width, `1.2dp` radius).
  - Wi-Fi arcs: `17dp x 13dp`, 3 concentric rounded arcs + dot.
  - Battery pill: `26dp x 12.5dp` rounded body (`3.5dp` radius) + `1.5dp x 4dp` right terminal cap, centered percentage inside pill.
  - Gap between right-side icons: `5dp`.

## 4. Lightweight Liquid Glass Rendering Rule (Vivo V27 5G)
- Always use `Ios27Tokens.kt` cached `Drawable.ConstantState` drawables (zero allocations in `onDraw` or scroll).
- Default to translucent fill + 1dp specular gradient border (0 GPU blur overhead).
- Optional Android 15 `RenderEffect.createBlurEffect(16f, 16f, Shader.TileMode.CLAMP)` may only be applied to static, non-scrolling panels and must remain user-toggleable.
