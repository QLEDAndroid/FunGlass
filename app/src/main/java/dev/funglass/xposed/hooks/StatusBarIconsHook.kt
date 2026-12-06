package dev.funglass.xposed.hooks

import android.content.Context
import android.content.res.ColorStateList
import android.content.res.XModuleResources
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.BatteryManager
import android.os.PowerManager
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.ImageView
import android.widget.LinearLayout
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_InitPackageResources
import de.robv.android.xposed.callbacks.XC_LoadPackage
import dev.funglass.xposed.MainHook
import dev.funglass.xposed.R
import dev.funglass.xposed.kit.Ios27Tokens
import dev.funglass.xposed.kit.IosBatteryPillView
import java.util.Collections
import java.util.WeakHashMap

/** iOS 27 status icons. Scoped hooks only: no global ImageView interceptors. */
object StatusBarIconsHook {
    private const val SIGNAL = "com.android.settingslib.graph.SignalDrawable"
    private const val WIFI = "com.android.systemui.statusbar.pipeline.wifi.ui.view.ModernStatusBarWifiView"
    private const val BATTERY = "com.vivo.systemui.battery.VivoBatteryMeterView"
    @Volatile private var res: XModuleResources? = null
    private val signalIcons = HashMap<Int, Drawable>()
    private val wifiDrawables = HashMap<Int, Drawable>()
    private val wifiChildren = Collections.synchronizedMap(WeakHashMap<View, ImageView>())
    private val wifiSynced = Collections.newSetFromMap(WeakHashMap<View, Boolean>())
    private val batteryPills = Collections.synchronizedMap(WeakHashMap<View, IosBatteryPillView>())
    private val wifiWhiteTint = ColorStateList.valueOf(Ios27Tokens.BATTERY_NORMAL)

    fun initLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        runCatching { hookSignal(lpparam) }.onFailure { err("signal", it) }
        runCatching { hookWifi(lpparam) }.onFailure { err("wifi", it) }
        runCatching { hookBattery(lpparam) }.onFailure { err("battery", it) }
    }

    fun initResources(resparam: XC_InitPackageResources.InitPackageResourcesParam, path: String) {
        runCatching {
            res = XModuleResources.createInstance(path, resparam.res)
            log("resources ready")
        }.onFailure { err("resources", it) }
    }

    private fun hookSignal(lpparam: XC_LoadPackage.LoadPackageParam) {
        val cls = find(SIGNAL, lpparam) ?: return
        XposedBridge.hookAllMethods(cls, "draw", object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) = runCatching {
                val src = param.thisObject as? Drawable ?: return@runCatching
                val canvas = param.args.firstOrNull { it is Canvas } as? Canvas ?: return@runCatching
                if (src.bounds.isEmpty) return@runCatching
                val icon = signalIcon(src.level and 0xFF) ?: return@runCatching
                icon.setBounds(src.bounds)
                icon.draw(canvas)
                param.setResult(null)
            }.onFailure { err("SignalDrawable.draw", it) }.let { }
        })
        log("SignalDrawable hooked")
    }

    private fun hookWifi(lpparam: XC_LoadPackage.LoadPackageParam) {
        val cls = find(WIFI, lpparam) ?: return
        XposedBridge.hookAllConstructors(cls, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) = runCatching {
                val view = param.thisObject as? View ?: return@runCatching
                view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {
                        runCatching { if (wifiSynced.add(v)) addWifiPreDraw(v) }.onFailure { err("wifi attach", it) }
                    }
                    override fun onViewDetachedFromWindow(v: View) = Unit
                })
            }.onFailure { err("wifi ctor", it) }.let { }
        })
        log("ModernStatusBarWifiView hooked")
    }

    private fun addWifiPreDraw(view: View) {
        view.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                runCatching { syncWifi(view) }.onFailure { err("wifi predraw", it) }
                return true
            }
        })
    }

    private fun syncWifi(view: View) {
        val child = wifiChildren[view]
            ?: (findChild(view, "wifi_signal") as? ImageView)?.also { wifiChildren[view] = it } ?: return
        val raw = child.drawable?.level ?: return
        val icon = wifiIcon(raw) ?: return
        // iOS 27: crisp bright #FFFFFFFF on both dark and light status bars.
        if (child.imageTintList !== wifiWhiteTint) child.imageTintList = wifiWhiteTint
        // Vivo dims the arcs via drawable-level / image alpha; force full alpha.
        child.alpha = 1f
        child.imageAlpha = 255
        if (child.colorFilter != null) child.colorFilter = null
        icon.setAlpha(255)
        if (child.drawable === icon) { child.invalidate(); return }
        icon.setLevel(raw)
        child.setImageDrawable(icon)
        child.invalidate()
    }

    private fun hookBattery(lpparam: XC_LoadPackage.LoadPackageParam) {
        val cls = find(BATTERY, lpparam) ?: return
        XposedBridge.hookAllConstructors(cls, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) = runCatching {
                val view = param.thisObject as? ViewGroup ?: return@runCatching
                view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                    override fun onViewAttachedToWindow(v: View) {
                        runCatching { attachBattery(v as ViewGroup) }.onFailure { err("battery attach", it) }
                    }
                    override fun onViewDetachedFromWindow(v: View) = Unit
                })
            }.onFailure { err("battery ctor", it) }.let { }
        })
        XposedBridge.hookAllMethods(cls, "onBatteryLevelChanged", object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                runCatching { onBatteryChanged(param) }.onFailure { err("onBatteryLevelChanged", it) }
            }
        })
        log("VivoBatteryMeterView hooked")
    }

    private fun attachBattery(parent: ViewGroup) {
        val pill = installPill(parent) ?: return
        val ctx = parent.context
        pill.update(readPercent(ctx), readCharging(ctx), readPowerSave(ctx))
        parent.invalidate()
    }

    private fun onBatteryChanged(param: XC_MethodHook.MethodHookParam) {
        val view = param.thisObject as? ViewGroup ?: return
        val pill = installPill(view) ?: return
        val ctx = view.context
        val level = param.args.filterIsInstance<Int>().firstOrNull { it in 0..100 }
        val bools = param.args.filterIsInstance<Boolean>()
        pill.update(level ?: readPercent(ctx), bools.getOrNull(0) ?: readCharging(ctx),
            bools.getOrNull(1) ?: readPowerSave(ctx))
        hideChildren(view, pill)
    }

    private fun installPill(parent: ViewGroup): IosBatteryPillView? {
        batteryPills[parent]?.let { return it }
        val pill = runCatching { IosBatteryPillView(parent.context) }.getOrNull() ?: return null
        val density = parent.resources.displayMetrics.density
        // iOS 27 battery: 25dp x 12.5dp rounded rectangle (not a full capsule).
        val lp = LinearLayout.LayoutParams(
            (25f * density + 0.5f).toInt(),
            (12.5f * density + 0.5f).toInt()
        )
        lp.gravity = Gravity.CENTER_VERTICAL
        parent.addView(pill, lp)
        parent.background = null
        batteryPills[parent] = pill
        hideChildren(parent, pill)
        return pill
    }

    private fun hideChildren(parent: ViewGroup, pill: View) {
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i)
            if (child !== pill) child.visibility = View.GONE
        }
        parent.visibility = View.VISIBLE
    }

    private fun signalIcon(level: Int): Drawable? {
        val bars = level.coerceIn(0, 4)
        synchronized(signalIcons) { signalIcons[bars]?.let { return it } }
        val module = res ?: return null
        val icon = runCatching { module.getDrawable(signalIds[bars], null) }.getOrNull() ?: return null
        synchronized(signalIcons) { signalIcons[bars] = icon }
        return icon
    }

    private fun wifiIcon(raw: Int): Drawable? {
        val bars = (raw and 0xFF).coerceIn(0, 4)
        val module = res ?: return null
        synchronized(wifiDrawables) { wifiDrawables[bars] }?.let { return it.also { d -> d.setLevel(raw) } }
        val built = runCatching { module.getDrawable(wifiIds[bars], null) }.getOrNull() ?: return null
        synchronized(wifiDrawables) { wifiDrawables[bars] = built }
        return built.also { it.setLevel(raw) }
    }

    private val signalIds = intArrayOf(R.drawable.ios_ic_signal_0, R.drawable.ios_ic_signal_1,
        R.drawable.ios_ic_signal_2, R.drawable.ios_ic_signal_3, R.drawable.ios_ic_signal_4)

    private val wifiIds = intArrayOf(R.drawable.ios_ic_wifi_0, R.drawable.ios_ic_wifi_1,
        R.drawable.ios_ic_wifi_2, R.drawable.ios_ic_wifi_3, R.drawable.ios_ic_wifi_4)

    private fun findChild(view: View, id: String): View? {
        val r = view.resources
        val resId = r.getIdentifier(id, "id", MainHook.SYSTEMUI_PKG).takeIf { it != 0 }
            ?: r.getIdentifier(id, "id", "com.vivo.systemuiplugin").takeIf { it != 0 }
            ?: r.getIdentifier(id, "id", "android")
        return if (resId != 0) view.findViewById(resId) else null
    }

    private fun find(name: String, lpparam: XC_LoadPackage.LoadPackageParam): Class<*>? =
        XposedHelpers.findClassIfExists(name, lpparam.classLoader)
            .also { if (it == null) log("$name missing") }

    private fun readPercent(ctx: Context): Int = runCatching {
        ctx.getSystemService(BatteryManager::class.java)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }.getOrNull()?.takeIf { it in 0..100 } ?: 100

    private fun readCharging(ctx: Context): Boolean = runCatching {
        val s = ctx.getSystemService(BatteryManager::class.java)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS)
        s == BatteryManager.BATTERY_STATUS_CHARGING || s == BatteryManager.BATTERY_STATUS_FULL
    }.getOrNull() == true

    private fun readPowerSave(ctx: Context): Boolean = runCatching {
        ctx.getSystemService(PowerManager::class.java)?.isPowerSaveMode
    }.getOrNull() == true

    private fun dp(ctx: Context, value: Int): Int =
        (value * ctx.resources.displayMetrics.density + 0.5f).toInt()

    private fun log(message: String) = XposedBridge.log("${MainHook.TAG} $message")
    private fun err(where: String, throwable: Throwable) =
        XposedBridge.log("${MainHook.TAG} ERROR: $where: $throwable")
}

