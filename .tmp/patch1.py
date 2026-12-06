import io, re, sys

def patch(path, pairs):
    with open(path, 'r', encoding='utf-8-sig', newline='') as f:
        s = f.read()
    for old, new in pairs:
        if old not in s:
            print(f"MISSING in {path}: {old[:60]!r}")
            sys.exit(1)
        s = s.replace(old, new, 1)
    with open(path, 'w', encoding='utf-8-sig', newline='') as f:
        f.write(s)
    print(f"OK {path}")

patch('app/src/main/java/dev/funglass/xposed/kit/IosBatteryPillView.kt', [
 (" * 27dp x 13dp rounded capsule + 2dp x 5dp terminal nub (1dp gap). Translucent\n * track + solid proportional fill (#30D158 charging / #FFFFFFFF normal /\n * #FF9F0A low-power / #FF453A <= 20%), centered bold digits WITHOUT '%'.",
  " * 25dp x 12.5dp iOS 27 rounded rectangle (3.5dp corner radius, flat top/bottom\n * edges) + 2dp x 5dp terminal nub (1dp gap). Translucent\n * track + solid proportional fill (#30D158 charging / #FFFFFFFF normal /\n * #FF9F0A low-power / #FF453A <= 20%), centered bold digits WITHOUT '%'."),
 ("    private val radius = 6.5f * density",
  "    private val radius = 3.5f * density"),
])

patch('app/src/main/java/dev/funglass/xposed/hooks/StatusBarIconsHook.kt', [
 ("import android.content.Context\nimport android.content.res.XModuleResources",
  "import android.content.Context\nimport android.content.res.ColorStateList\nimport android.content.res.XModuleResources"),
 ("import dev.funglass.xposed.kit.IosBatteryPillView\nimport java.util.Collections",
  "import dev.funglass.xposed.kit.Ios27Tokens\nimport dev.funglass.xposed.kit.IosBatteryPillView\nimport java.util.Collections"),
 ("    private val batteryPills = Collections.synchronizedMap(WeakHashMap<View, IosBatteryPillView>())",
  "    private val batteryPills = Collections.synchronizedMap(WeakHashMap<View, IosBatteryPillView>())\n    private val wifiWhiteTint = ColorStateList.valueOf(Ios27Tokens.BATTERY_NORMAL)"),
 ("""        val raw = child.drawable?.level ?: return
        val icon = wifiIcon(raw) ?: return
        if (child.drawable === icon) return
        icon.setLevel(raw)
        child.setImageDrawable(icon)""",
  """        val raw = child.drawable?.level ?: return
        val icon = wifiIcon(raw) ?: return
        // iOS 27: crisp bright #FFFFFFFF on both dark and light status bars.
        if (child.imageTintList !== wifiWhiteTint) child.imageTintList = wifiWhiteTint
        if (child.colorFilter != null) child.colorFilter = null
        if (child.drawable === icon) return
        icon.setLevel(raw)
        child.setImageDrawable(icon)"""),
 ("""        val lp = LinearLayout.LayoutParams(dp(parent.context, 27), dp(parent.context, 13))""",
  """        val density = parent.resources.displayMetrics.density
        // iOS 27 battery: 25dp x 12.5dp rounded rectangle (not a full capsule).
        val lp = LinearLayout.LayoutParams(
            (25f * density + 0.5f).toInt(),
            (12.5f * density + 0.5f).toInt()
        )"""),
])
