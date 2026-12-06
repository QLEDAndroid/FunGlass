package dev.funglass.xposed.hooks

import android.content.res.Resources
import android.content.res.XModuleResources
import android.graphics.drawable.Drawable
import android.os.BatteryManager
import android.os.PowerManager
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_InitPackageResources
import de.robv.android.xposed.callbacks.XC_LoadPackage
import dev.funglass.xposed.MainHook
import dev.funglass.xposed.R
import dev.funglass.xposed.kit.BatteryPillDrawable
import java.util.concurrent.ConcurrentHashMap

/**
 * Phase 1: iOS 27 status bar icons + Vivo battery pill.
 *
 * Layers:
 *  1. Resource replacement for known AOSP/Vivo drawable names (covers inflated icons).
 *  2. Post-attach ImageView setters: setImageResource / setImageDrawable / setImageLevel hooks on
 *     ModernStatusBarWifiView / ModernStatusBarMobileView children (pipeline injects drawables late).
 *  3. VivoBatteryMeterView: children hidden, background replaced with a cached-paint
 *     BatteryPillDrawable (zero allocations per draw).
 */
object StatusBarIconsHook {

    private const val WIFI_VIEW =
        "com.android.systemui.statusbar.pipeline.wifi.ui.view.ModernStatusBarWifiView"
    private const val MOBILE_VIEW =
        "com.android.systemui.statusbar.pipeline.mobile.ui.view.ModernStatusBarMobileView"
    private const val BATTERY_VIEW = "com.vivo.systemui.battery.VivoBatteryMeterView"

    private const val ID_WIFI_SIGNAL = "wifi_signal"
    private const val ID_MOBILE_SIGNAL = "mobile_signal"
    private const val ID_MOBILE_TYPE = "mobile_type"

    private val wifiLevelNames: List<Pair<Int, List<String>>> = listOf(
        0 to listOf("ic_wifi_signal_0", "stat_sys_wifi_signal_0", "stat_sys_wifi_signal_0_fully", "vivo_stat_sys_wifi_signal_0"),
        1 to listOf("ic_wifi_signal_1", "stat_sys_wifi_signal_1", "stat_sys_wifi_signal_1_fully", "vivo_stat_sys_wifi_signal_1"),
        2 to listOf("ic_wifi_signal_2", "stat_sys_wifi_signal_2", "stat_sys_wifi_signal_2_fully", "vivo_stat_sys_wifi_signal_2"),
        3 to listOf("ic_wifi_signal_3", "stat_sys_wifi_signal_3", "stat_sys_wifi_signal_3_fully", "vivo_stat_sys_wifi_signal_3"),
        4 to listOf("ic_wifi_signal_4", "stat_sys_wifi_signal_4", "stat_sys_wifi_signal_4_fully", "vivo_stat_sys_wifi_signal_4")
    )

    private val signalLevelNames: List<Pair<Int, List<String>>> = listOf(
        0 to listOf("ic_signal_cellular_0_4_bar", "stat_sys_signal_0", "stat_sys_signal_0_4_bar", "vivo_stat_sys_signal_0"),
        1 to listOf("ic_signal_cellular_1_4_bar", "stat_sys_signal_1", "stat_sys_signal_1_4_bar", "vivo_stat_sys_signal_1"),
        2 to listOf("ic_signal_cellular_2_4_bar", "stat_sys_signal_2", "stat_sys_signal_2_4_bar", "vivo_stat_sys_signal_2"),
        3 to listOf("ic_signal_cellular_3_4_bar", "stat_sys_signal_3", "stat_sys_signal_3_4_bar", "vivo_stat_sys_signal_3"),
        4 to listOf("ic_signal_cellular_4_4_bar", "stat_sys_signal_4", "stat_sys_signal_4_4_bar", "vivo_stat_sys_signal_4")
    )

    private val miscNames: List<Pair<Int, List<String>>> = listOf(
        R.drawable.ios_ic_alarm to listOf("stat_sys_alarm", "stat_sys_alarm_dim", "vivo_stat_sys_alarm"),
        R.drawable.ios_ic_dnd to listOf("stat_sys_dnd", "stat_sys_dnd_total_silence", "stat_sys_zen_important", "stat_sys_zen_none", "vivo_stat_sys_dnd"),
        R.drawable.ios_ic_bluetooth to listOf("stat_sys_data_bluetooth", "stat_sys_data_bluetooth_connected", "vivo_stat_sys_data_bluetooth")
    )

    private val badgeNames: List<Pair<Int, List<String>>> = listOf(
        R.drawable.ios_ic_badge_5g to listOf(
            "stat_sys_data_network_5g", "stat_sys_data_connected_5g", "stat_sys_5g",
            "vivo_stat_sys_5g", "vivo_stat_sys_data_network_5g", "vivo_5g"
        ),
        R.drawable.ios_ic_badge_4g to listOf(
            "stat_sys_data_network_4g", "stat_sys_data_connected_4g", "stat_sys_4g",
            "vivo_stat_sys_4g", "vivo_stat_sys_data_network_4g", "vivo_4g"
        ),
        R.drawable.ios_ic_badge_lte to listOf(
            "stat_sys_data_network_lte", "stat_sys_data_connected_lte", "stat_sys_lte",
            "vivo_stat_sys_lte", "vivo_stat_sys_data_network_lte", "vivo_lte"
        )
    )

    /** drawable resource name -> kit drawable id. */
    private val nameToKit: Map<String, Int> = buildMap {
        wifiLevelNames.forEach { (level, names) -> names.forEach { put(it, wifiKitId(level)) } }
        signalLevelNames.forEach { (level, names) -> names.forEach { put(it, signalKitId(level)) } }
        miscNames.forEach { (id, names) -> names.forEach { put(it, id) } }
        badgeNames.forEach { (id, names) -> names.forEach { put(it, id) } }
    }

    private fun wifiKitId(level: Int) = when (level) {
        0 -> R.drawable.ios_ic_wifi_0
        1 -> R.drawable.ios_ic_wifi_1
        2 -> R.drawable.ios_ic_wifi_2
        3 -> R.drawable.ios_ic_wifi_3
        else -> R.drawable.ios_ic_wifi_4
    }

    private fun signalKitId(level: Int) = when (level) {
        0 -> R.drawable.ios_ic_signal_0
        1 -> R.drawable.ios_ic_signal_1
        2 -> R.drawable.ios_ic_signal_2
        3 -> R.drawable.ios_ic_signal_3
        else -> R.drawable.ios_ic_signal_4
    }

    @Volatile private var moduleRes: XModuleResources? = null

    /** Re-entrancy guard: replacing a drawable calls setImageDrawable() again. */
    private val replacing = ThreadLocal<Boolean>()

    private val kitStates = ConcurrentHashMap<Int, Drawable.ConstantState>()
    @Volatile private var wifiStateLevels: Map<Drawable.ConstantState, Int>? = null
    @Volatile private var signalStateLevels: Map<Drawable.ConstantState, Int>? = null
    @Volatile private var badgeStateLevels: Map<Drawable.ConstantState, Int>? = null

    fun initLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        runCatching { hookImageSetters(lpparam) }
            .onFailure { XposedBridge.log("${MainHook.TAG} Image setter hook error: $it") }
        runCatching { hookBattery(lpparam) }
            .onFailure { XposedBridge.log("${MainHook.TAG} Battery hook error: $it") }
    }

    fun initResources(
        resparam: XC_InitPackageResources.InitPackageResourcesParam,
        modulePath: String
    ) {
        val modRes = runCatching {
            XModuleResources.createInstance(modulePath, resparam.res)
        }.getOrElse {
            XposedBridge.log("${MainHook.TAG} Module resources error: $it")
            return
        }
        moduleRes = modRes

        var replaced = 0
        for ((name, kitId) in nameToKit) {
            runCatching {
                val resId = resparam.res.getIdentifier(name, "drawable", MainHook.SYSTEMUI_PKG)
                if (resId != 0) {
                    resparam.res.setReplacement(
                        MainHook.SYSTEMUI_PKG, "drawable", name, modRes.fwd(kitId)
                    )
                    replaced++
                }
            }.onFailure { XposedBridge.log("${MainHook.TAG} Drawable replace error ($name): $it") }
        }
        XposedBridge.log("${MainHook.TAG} Phase1 resource replacements applied: $replaced/${nameToKit.size}")
    }

    private fun hookImageSetters(lpparam: XC_LoadPackage.LoadPackageParam) {
        XposedHelpers.findAndHookMethod(
            ImageView::class.java, "setImageResource", Int::class.javaPrimitiveType,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    runCatching {
                        if (replacing.get() == true) return
                        val view = param.thisObject as? ImageView ?: return
                        applyByResourceId(view, param.args[0] as Int)
                    }.onFailure { XposedBridge.log("${MainHook.TAG} setImageResource error: $it") }
                }
            }
        )

        XposedHelpers.findAndHookMethod(
            ImageView::class.java, "setImageDrawable", Drawable::class.java,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    runCatching {
                        if (replacing.get() == true) return
                        val view = param.thisObject as? ImageView ?: return
                        val drawable = param.args[0] as? Drawable ?: return
                        applyByDrawable(view, drawable)
                    }.onFailure { XposedBridge.log("${MainHook.TAG} setImageDrawable error: $it") }
                }
            }
        )

        XposedHelpers.findAndHookMethod(
            ImageView::class.java, "setImageLevel", Int::class.javaPrimitiveType,
            object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    runCatching {
                        val view = param.thisObject as? ImageView ?: return
                        val level = param.args[0] as Int
                        if (hasAncestor(view, BATTERY_VIEW)) {
                            updateBattery(view, levelToPercent(level))
                            return
                        }
                        if (replacing.get() == true) return
                        applyByLevel(view, level)
                    }.onFailure { XposedBridge.log("${MainHook.TAG} setImageLevel error: $it") }
                }
            }
        )
        XposedBridge.log("${MainHook.TAG} Phase1 ImageView setters hooked")
    }

    private fun applyByResourceId(view: ImageView, resId: Int) {
        if (resId == 0) return
        val name = runCatching { view.resources.getResourceEntryName(resId) }.getOrNull() ?: return
        if (name.contains("battery")) {
            if (hasAncestor(view, BATTERY_VIEW)) {
                parseBatteryPercent(name)?.let { updateBattery(view, it) }
            }
            return
        }
        val kitId = nameToKit[name] ?: return
        swapToKit(view, kitId)
    }

    private fun applyByDrawable(view: ImageView, drawable: Drawable) {
        if (view.id == View.NO_ID) return
        val name = runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull() ?: return
        when (name) {
            ID_WIFI_SIGNAL -> {
                if (!hasAncestor(view, WIFI_VIEW)) return
                val state = drawable.constantState ?: return
                val level = stateLevels(view.resources, isWifi = true)[state] ?: return
                swapToKit(view, wifiKitId(level))
            }
            ID_MOBILE_SIGNAL -> {
                if (!hasAncestor(view, MOBILE_VIEW)) return
                val state = drawable.constantState ?: return
                val level = stateLevels(view.resources, isWifi = false)[state] ?: return
                swapToKit(view, signalKitId(level))
            }
            ID_MOBILE_TYPE -> {
                if (!hasAncestor(view, MOBILE_VIEW)) return
                val state = drawable.constantState ?: return
                val badge = badgeLevels(view.resources)[state] ?: return
                swapToKit(view, badge)
            }
        }
    }

    private fun applyByLevel(view: ImageView, level: Int) {
        if (view.id == View.NO_ID) return
        val name = runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull() ?: return
        val bars = levelToBars(level)
        when (name) {
            ID_WIFI_SIGNAL -> if (hasAncestor(view, WIFI_VIEW)) swapToKit(view, wifiKitId(bars))
            ID_MOBILE_SIGNAL -> if (hasAncestor(view, MOBILE_VIEW)) swapToKit(view, signalKitId(bars))
        }
    }

    private fun levelToBars(level: Int): Int = when {
        level <= 0 -> 0
        level <= 4 -> level
        level <= 100 -> ((level + 24) / 25).coerceIn(0, 4)
        else -> ((level + 2499) / 2500).coerceIn(0, 4)
    }

    private fun levelToPercent(level: Int): Int = when {
        level <= 100 -> level.coerceIn(0, 100)
        else -> (level / 100).coerceIn(0, 100)
    }

    private fun stateLevels(res: Resources, isWifi: Boolean): Map<Drawable.ConstantState, Int> {
        val cached = if (isWifi) wifiStateLevels else signalStateLevels
        if (cached != null) return cached
        val names = if (isWifi) wifiLevelNames else signalLevelNames
        val built = buildStateLevels(res, names)
        if (isWifi) wifiStateLevels = built else signalStateLevels = built
        return built
    }

    private fun badgeLevels(res: Resources): Map<Drawable.ConstantState, Int> {
        badgeStateLevels?.let { return it }
        val built = buildStateLevels(res, badgeNames)
        badgeStateLevels = built
        return built
    }

    private fun buildStateLevels(
        res: Resources,
        names: List<Pair<Int, List<String>>>
    ): Map<Drawable.ConstantState, Int> {
        val out = HashMap<Drawable.ConstantState, Int>()
        for ((kitId, candidates) in names) {
            for (candidate in candidates) {
                runCatching {
                    val id = res.getIdentifier(candidate, "drawable", MainHook.SYSTEMUI_PKG)
                    if (id == 0) return@runCatching
                    val drawable = res.getDrawable(id, null)
                    drawable.constantState?.let { out[it] = kitId }
                }
            }
        }
        return out
    }

    private fun hasAncestor(view: View, className: String): Boolean {
        var current: View? = view
        var hops = 0
        while (current != null && hops < 6) {
            if (current.javaClass.name.contains(className)) return true
            current = runCatching { current.parent as? View }.getOrNull()
            hops++
        }
        return false
    }

    private fun swapToKit(view: ImageView, kitId: Int) {
        val modRes = moduleRes ?: return
        val state = kitStates.getOrPut(kitId) {
            runCatching { modRes.getDrawable(kitId, null)?.constantState }.getOrNull() ?: return
        }
        val drawable = runCatching { state.newDrawable(modRes) }.getOrNull() ?: return
        replacing.set(true)
        try {
            view.setImageDrawable(drawable)
        } finally {
            replacing.set(false)
        }
    }

    private fun hookBattery(lpparam: XC_LoadPackage.LoadPackageParam) {
        val batteryClass = XposedHelpers.findClassIfExists(BATTERY_VIEW, lpparam.classLoader)
        if (batteryClass == null) {
            XposedBridge.log("${MainHook.TAG} Battery class not found: $BATTERY_VIEW")
            return
        }
        XposedBridge.hookAllConstructors(batteryClass, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                runCatching {
                    val view = param.thisObject as? View ?: return
                    view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: View) {
                            runCatching { installBatteryPill(v) }
                                .onFailure { XposedBridge.log("${MainHook.TAG} Battery pill install error: $it") }
                        }

                        override fun onViewDetachedFromWindow(v: View) = Unit
                    })
                }.onFailure { XposedBridge.log("${MainHook.TAG} Battery listener error: $it") }
            }
        })
        XposedBridge.log("${MainHook.TAG} Phase1 VivoBatteryMeterView hooked")
    }

    private fun installBatteryPill(view: View) {
        if (view.background is BatteryPillDrawable) return
        runCatching { (view as? ImageView)?.setImageDrawable(null) }
        runCatching {
            (view as? ViewGroup)?.let { group ->
                for (i in 0 until group.childCount) {
                    group.getChildAt(i)?.visibility = View.INVISIBLE
                }
            }
        }
        val pill = BatteryPillDrawable(view.resources.displayMetrics.density)
        view.background = pill
        updateBattery(view, -1)
        XposedBridge.log("${MainHook.TAG} Battery pill installed on ${view.javaClass.name}")
    }

    private fun updateBattery(view: View, percentHint: Int) {
        val batteryView = findBatteryView(view) ?: return
        val pill = batteryView.background as? BatteryPillDrawable ?: return
        val ctx = batteryView.context
        val bm = runCatching { ctx.getSystemService(BatteryManager::class.java) }.getOrNull()
        val pm = runCatching { ctx.getSystemService(PowerManager::class.java) }.getOrNull()
        val percent = if (percentHint >= 0) percentHint
        else runCatching { bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) }.getOrNull()
            ?.takeIf { it in 0..100 } ?: 100
        val status = runCatching { bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS) }.getOrNull()
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val powerSave = runCatching { pm?.isPowerSaveMode }.getOrNull() == true
        pill.setBatteryState(percent, charging, powerSave)
    }

    private fun findBatteryView(view: View): View? {
        var current: View? = view
        var hops = 0
        while (current != null && hops < 6) {
            if (current.javaClass.name.contains(BATTERY_VIEW)) return current
            current = runCatching { current.parent as? View }.getOrNull()
            hops++
        }
        return null
    }

    private fun parseBatteryPercent(name: String): Int? {
        var result: Int? = null
        var num = -1
        for (ch in name) {
            if (ch.isDigit()) {
                num = if (num < 0) ch - '0' else num * 10 + (ch - '0')
            } else if (num >= 0) {
                if (num <= 100) result = num
                num = -1
            }
        }
        if (num in 0..100) result = num
        return result
    }
}
