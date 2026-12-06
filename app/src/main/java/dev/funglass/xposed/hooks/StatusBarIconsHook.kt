package dev.funglass.xposed.hooks

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Resources
import android.content.res.XModuleResources
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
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
import java.lang.reflect.Method
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Phase 1: iOS 27 status bar icons + Vivo battery pill.
 *
 * Layers:
 *  1. Resource replacement for known AOSP/Vivo drawable names (covers inflated icons).
 *  2. Post-attach ImageView setters: setImageResource / setImageDrawable / setImageLevel hooks on
 *     ModernStatusBarWifiView / ModernStatusBarMobileView children (pipeline injects drawables late).
 *  3. SignalDrawable.draw(Canvas) hook: draws 4 thick rounded ascending iOS bars directly and
 *     skips the stock AOSP canvas triangle/rect rendering.
 *  4. StatusBarIconView.set(StatusBarIcon): logs the exact slot resource names once and swaps
 *     alarm / DND / Bluetooth / Wi-Fi icons by name heuristic.
 *  5. VivoBatteryMeterView: stock onDraw suppressed, children hidden, a cached-paint
 *     BatteryPillDrawable renders the solid iOS 27 capsule directly on the canvas.
 */
object StatusBarIconsHook {

    private const val WIFI_VIEW =
        "com.android.systemui.statusbar.pipeline.wifi.ui.view.ModernStatusBarWifiView"
    private const val MOBILE_VIEW =
        "com.android.systemui.statusbar.pipeline.mobile.ui.view.ModernStatusBarMobileView"
    private const val BATTERY_VIEW = "com.vivo.systemui.battery.VivoBatteryMeterView"
    private const val STATUS_BAR_ICON_VIEW =
        "com.android.systemui.statusbar.StatusBarIconView"
    private const val STATUS_BAR_ICON =
        "com.android.internal.statusbar.StatusBarIcon"
    private const val SIGNAL_DRAWABLE =
        "com.android.settingslib.graph.SignalDrawable"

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
        R.drawable.ios_ic_alarm to listOf("stat_sys_alarm", "stat_sys_alarm_clock", "ic_alarm", "vivo_stat_sys_alarm"),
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
    /** One-shot resource-name discovery log (bounded by uniqueness, never repeats). */
    private val loggedNames: MutableSet<String> =
        Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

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
    /** Cached official Apple vector Drawables for cellular signal (drawn via SignalDrawable.draw). */
    private val signalVectors = ConcurrentHashMap<Int, Drawable>()
    @Volatile private var wifiStateLevels: Map<Drawable.ConstantState, Int>? = null
    @Volatile private var signalStateLevels: Map<Drawable.ConstantState, Int>? = null
    @Volatile private var badgeStateLevels: Map<Drawable.ConstantState, Int>? = null

    /** Latest decoded bar level (0..4) per icon ImageView, survives drawable replacement. */
    private val viewLevels: MutableMap<ImageView, Int> =
        Collections.synchronizedMap(WeakHashMap<ImageView, Int>())

    /** Cached battery pill per VivoBatteryMeterView. */
    private val pillByView: MutableMap<View, BatteryPillDrawable> =
        Collections.synchronizedMap(WeakHashMap<View, BatteryPillDrawable>())

    @Volatile private var batteryReceiverRegistered = false

    fun initLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        runCatching { hookImageSetters(lpparam) }
            .onFailure { XposedBridge.log("${MainHook.TAG} Image setter hook error: $it") }
        runCatching { hookSignalDrawable(lpparam) }
            .onFailure { XposedBridge.log("${MainHook.TAG} SignalDrawable hook error: $it") }
        runCatching { hookStatusBarIconView(lpparam) }
            .onFailure { XposedBridge.log("${MainHook.TAG} StatusBarIconView hook error: $it") }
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

    // ------------------------------------------------------------------
    // SignalDrawable.draw -> real iOS 4-bar cellular signal
    // ------------------------------------------------------------------

    /**
     * Android 15 SystemUI draws the cellular bars via
     * com.android.settingslib.graph.SignalDrawable.draw(Canvas) (canvas code, not XML),
     * so XML resource replacement can never affect it. Hook draw() and render the
     * iOS 27 geometry directly, then skip the original.
     */
    private fun hookSignalDrawable(lpparam: XC_LoadPackage.LoadPackageParam) {
        val signalClass = XposedHelpers.findClassIfExists(SIGNAL_DRAWABLE, lpparam.classLoader)
        if (signalClass == null) {
            XposedBridge.log("${MainHook.TAG} SignalDrawable class not found: $SIGNAL_DRAWABLE")
            return
        }
        var hookedDraw = runCatching {
            XposedBridge.hookAllMethods(signalClass, "draw", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    runCatching {
                        if (param.args.size != 1) return
                        val drawable = param.thisObject as? Drawable ?: return
                        val canvas = param.args[0] as? Canvas ?: return
                        val level = decodeBarLevel(drawable.level)
                        val tint = runCatching {
                            (XposedHelpers.getObjectField(drawable, "mForegroundPaint") as? Paint)?.color
                        }.getOrNull() ?: runCatching {
                            (XposedHelpers.getObjectField(drawable, "mPaint") as? Paint)?.color
                        }.getOrNull() ?: 0xFFFFFFFF.toInt()
                        val drewOfficial = drawOfficialSignal(canvas, drawable.bounds, level, tint)
                        if (!drewOfficial) {
                            // Fallback: hand-drawn 4-bar geometry if module vectors unavailable.
                            IosSignalBars.draw(canvas, drawable.bounds, level, tint)
                        }
                        param.setResult(null) // skip stock AOSP triangle/rect rendering
                    }.onFailure { XposedBridge.log("${MainHook.TAG} SignalDrawable draw error: $it") }
                }
            })
        }.getOrNull()
        if (hookedDraw == null || hookedDraw.isEmpty()) {
            XposedBridge.log("${MainHook.TAG} SignalDrawable.draw not hookable")
            return
        }
        XposedBridge.log("${MainHook.TAG} Phase1 SignalDrawable.draw hooked (${hookedDraw.size})")
    }
    /** Draws official Apple iOS 27 signal vectors; false if unavailable. */
    private fun drawOfficialSignal(canvas: Canvas, bounds: Rect, level: Int, tint: Int): Boolean {
        val modRes = moduleRes ?: return false
        val kitId = signalKitId(level)
        val d = signalVectors.getOrPut(kitId) {
            runCatching { modRes.getDrawable(kitId, null) }.getOrNull() ?: return false
        }
        d.setBounds(bounds)
        d.setTint(tint)
        d.draw(canvas)
        return true
    }


    /**
     * Cached renderer for 4 thick, rounded, ascending iOS-proportioned bars.
     * Single shared instance: SystemUI draws the status bar on one thread and
     * every object below is allocated exactly once.
     */
    private object IosSignalBars {
        private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = 0xFFFFFFFF.toInt()
        }
        private val barRect = RectF()

        fun draw(canvas: Canvas, bounds: android.graphics.Rect, level: Int, tint: Int) {
            if (bounds.isEmpty) return
            val w = bounds.width().toFloat()
            val h = bounds.height().toFloat()
            if (w <= 0f || h <= 0f) return
            // iOS 27 proportions: 4 bars, thick ascending, small gaps.
            val barW = w * 0.165f
            val gap = w * 0.072f
            val r = barW / 2f
            val step = barW + gap
            val left0 = bounds.left + (w - (4f * barW + 3f * gap)) / 2f
            val bottom = bounds.bottom.toFloat()
            val activeBars = level.coerceIn(0, 4)
            val baseRgb = tint and 0x00FFFFFF
            val tintAlpha = (tint ushr 24) and 0xFF
            for (i in 0 until 4) {
                val barH = h * (i + 1) / 4f
                val left = left0 + i * step
                barRect.set(left, bottom - barH, left + barW, bottom)
                barPaint.color = if (i < activeBars) {
                    baseRgb or (if (tintAlpha == 0) 0xFF000000.toInt() else tintAlpha shl 24)
                } else {
                    baseRgb or INACTIVE_ALPHA
                }
                canvas.drawRoundRect(barRect, r, r, barPaint)
            }
        }

        private const val INACTIVE_ALPHA = 0x4D000000 // 30% alpha
    }
    // ------------------------------------------------------------------
    // StatusBarIconView.set -> alarm / DND / Bluetooth / Wi-Fi slot icons
    // ------------------------------------------------------------------

    private fun hookStatusBarIconView(lpparam: XC_LoadPackage.LoadPackageParam) {
        val viewClass = XposedHelpers.findClassIfExists(STATUS_BAR_ICON_VIEW, lpparam.classLoader)
        if (viewClass == null) {
            XposedBridge.log("${MainHook.TAG} StatusBarIconView class not found")
            return
        }
        val iconClass = XposedHelpers.findClassIfExists(STATUS_BAR_ICON, lpparam.classLoader)
        val method: Method? = if (iconClass != null) {
            runCatching {
                viewClass.getMethod("set", iconClass).also {
                    it.isAccessible = true
                }
            }.getOrNull()
        } else null

        if (method != null) {
            XposedBridge.hookMethod(method, slotIconCallback())
            XposedBridge.log("${MainHook.TAG} Phase1 StatusBarIconView.set hooked")
        } else {
            // Fallback: hook every set() overload and filter by argument class name.
            val hooked = runCatching {
                XposedBridge.hookAllMethods(viewClass, "set", object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        runCatching {
                            val icon = param.args.firstOrNull() ?: return
                            if (!icon.javaClass.name.endsWith("StatusBarIcon")) return
                            handleSlotIcon(param.thisObject, icon)
                        }.onFailure { XposedBridge.log("${MainHook.TAG} StatusBarIconView.set error: $it") }
                    }
                })
            }.getOrNull()
            XposedBridge.log(
                "${MainHook.TAG} Phase1 StatusBarIconView.set fallback hooked (${hooked?.size ?: 0})"
            )
        }
    }

    private fun slotIconCallback() = object : XC_MethodHook() {
        override fun afterHookedMethod(param: MethodHookParam) {
            runCatching {
                val icon = param.args.firstOrNull() ?: return
                handleSlotIcon(param.thisObject, icon)
            }.onFailure { XposedBridge.log("${MainHook.TAG} StatusBarIconView.set error: $it") }
        }
    }

    private fun handleSlotIcon(viewObj: Any?, icon: Any) {
        val view = viewObj as? ImageView ?: return
        val iconObj = runCatching { XposedHelpers.getObjectField(icon, "icon") }.getOrNull() ?: return
        val resId = runCatching {
            (iconObj as android.graphics.drawable.Icon).resId
        }.getOrNull() ?: 0
        val name = if (resId != 0) {
            runCatching { view.resources.getResourceEntryName(resId) }.getOrNull()
        } else {
            runCatching { (iconObj as android.graphics.drawable.Icon).type }.getOrNull()
                ?.let { "type$it" }
        }
        if (name != null) {
            logResNameOnce("slot", name, resId)
            val kitId = heuristicKitId(name)
            if (kitId != 0) swapToKit(view, kitId)
        }
    }

    // ------------------------------------------------------------------
    // ImageView setters (post-attach pipeline injection)
    // ------------------------------------------------------------------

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
        // Exact known-name map first.
        nameToKit[name]?.let { swapToKit(view, it); return }
        // Vivo-specific names: log once + heuristic swap.
        val isWifi = hasAncestor(view, WIFI_VIEW) ||
            runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull() == ID_WIFI_SIGNAL
        val isMobile = hasAncestor(view, MOBILE_VIEW) ||
            runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull() == ID_MOBILE_SIGNAL
        if (isWifi) {
            logResNameOnce("wifi", name, resId)
            val digit = wifiLevelFromName(name)
            if (digit >= 0) swapToKit(view, wifiKitId(digit))
            return
        }
        if (isMobile) {
            logResNameOnce("mobile", name, resId)
            val kitId = heuristicKitId(name)
            if (kitId != 0) swapToKit(view, kitId)
            return
        }
        val kitId = heuristicKitId(name)
        if (kitId != 0) {
            swapToKit(view, kitId)
            return
        }
        logResNameOnce("icon", name, resId)
    }
    /** Name-substring heuristic for Vivo icon resource names. */
    private fun heuristicKitId(name: String): Int {
        val n = name.lowercase()
        return when {
            n.contains("alarm") -> R.drawable.ios_ic_alarm
            n.contains("dnd") || n.contains("zen") -> R.drawable.ios_ic_dnd
            n.contains("bluetooth") -> R.drawable.ios_ic_bluetooth
            n.contains("5g") -> R.drawable.ios_ic_badge_5g
            n.contains("4g") -> R.drawable.ios_ic_badge_4g
            n.contains("lte") -> R.drawable.ios_ic_badge_lte
            n.contains("wifi") -> {
                val d = wifiLevelFromName(n)
                if (d >= 0) wifiKitId(d) else 0
            }
            n.contains("signal") || n.contains("cellular") -> {
                val d = firstDigit(n)
                if (d in 0..4) signalKitId(d) else 0
            }
            else -> 0
        }
    }

    /** First 0..4 digit in a wifi/signal name, -1 when absent. */
    private fun wifiLevelFromName(name: String): Int {
        val d = firstDigit(name)
        return if (d in 0..4) d else -1
    }

    private fun firstDigit(s: String): Int {
        for (c in s) if (c.isDigit()) return c - '0'
        return -1
    }

    private fun logResNameOnce(tag: String, name: String, resId: Int) {
        if (loggedNames.add("$tag|$name")) {
            XposedBridge.log("${MainHook.TAG} Phase1 resname [$tag] $name id=$resId")
        }
    }

    private fun applyByDrawable(view: ImageView, drawable: Drawable) {
        if (view.id == View.NO_ID) return
        val name = runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull() ?: return
        when (name) {
            ID_WIFI_SIGNAL -> {
                if (!hasAncestor(view, WIFI_VIEW)) return
                val level = viewLevels[view] ?: decodeBarLevel(drawable.level)
                viewLevels[view] = level
                swapToKit(view, wifiKitId(level))
            }
            ID_MOBILE_SIGNAL -> {
                val level = viewLevels[view] ?: decodeBarLevel(drawable.level)
                viewLevels[view] = level
                if (isSignalDrawable(drawable)) return // draw() hook renders the iOS bars
                if (!hasAncestor(view, MOBILE_VIEW)) return
                swapToKit(view, signalKitId(level))
            }
            ID_MOBILE_TYPE -> {
                if (!hasAncestor(view, MOBILE_VIEW)) return
                val state = drawable.constantState ?: return
                val badge = badgeLevels(view.resources)[state] ?: return
                swapToKit(view, badge)
            }
            else -> {
                if (hasAncestor(view, WIFI_VIEW) || hasAncestor(view, MOBILE_VIEW)) {
                    logResNameOnce("child", name, view.id)
                }
            }
        }
    }

    private fun applyByLevel(view: ImageView, level: Int) {
        if (view.id == View.NO_ID) return
        val name = runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull() ?: return
        val bars = decodeBarLevel(level)
        viewLevels[view] = bars
        when (name) {
            ID_WIFI_SIGNAL -> if (hasAncestor(view, WIFI_VIEW)) swapToKit(view, wifiKitId(bars))
            ID_MOBILE_SIGNAL -> {
                if (!hasAncestor(view, MOBILE_VIEW)) return
                val drawable = view.drawable ?: return
                if (!isSignalDrawable(drawable)) swapToKit(view, signalKitId(bars))
            }
        }
    }

    private fun isSignalDrawable(drawable: Drawable): Boolean =
        drawable.javaClass.name.contains("SignalDrawable")

    /** SignalDrawable packs the bar count in the low byte; other drawables use 0..10000. */
    private fun decodeBarLevel(raw: Int): Int {
        val low = raw and 0xFF
        return if (low in 0..4) low else levelToBars(raw)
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
        val tintList = view.imageTintList
        val oldFilter = view.drawable?.colorFilter
        replacing.set(true)
        try {
            view.setImageDrawable(drawable)
            if (tintList != null) view.imageTintList = tintList
            else oldFilter?.let { filter -> view.imageTintList = null; drawable.colorFilter = filter }
        } finally {
            replacing.set(false)
        }
    }
    // ------------------------------------------------------------------
    // Vivo battery pill (solid iOS 27 capsule)
    // ------------------------------------------------------------------

    private fun hookBattery(lpparam: XC_LoadPackage.LoadPackageParam) {
        val batteryClass = XposedHelpers.findClassIfExists(BATTERY_VIEW, lpparam.classLoader)
        if (batteryClass == null) {
            XposedBridge.log("${MainHook.TAG} Battery class not found: $BATTERY_VIEW")
            return
        }

        // 1) Suppress the stock hollow-outline + "100%" onDraw and render our capsule.
        runCatching {
            val drawMethod = findOwnDrawMethod(batteryClass)
            if (drawMethod == null) {
                XposedBridge.log("${MainHook.TAG} Battery onDraw not declared; falling back to background")
                return@runCatching
            }
            XposedBridge.hookMethod(drawMethod, object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    runCatching {
                        val view = param.thisObject as? View ?: return
                        val pill = pillByView[view] ?: BatteryPillDrawable(view.resources.displayMetrics.density).also {
                            pillByView[view] = it
                            it.setBatteryState(readBatteryPercent(view.context), readCharging(view.context), readPowerSave(view.context))
                        }
                        if (view.visibility != View.VISIBLE) view.visibility = View.VISIBLE
                        val canvas = param.args[0] as? Canvas ?: return
                        if (view.width <= 0 || view.height <= 0) return
                        pill.setDarkMode(view.resources.configuration.isNightModeActive)
                        pill.setBounds(0, 0, view.width, view.height)
                        pill.draw(canvas)
                        param.setResult(null) // skip stock draw completely
                    }.onFailure { XposedBridge.log("${MainHook.TAG} Battery onDraw error: $it") }
                }
            })
            XposedBridge.log(
                "${MainHook.TAG} Phase1 battery onDraw hooked: " +
                    "${drawMethod.declaringClass.name}#${drawMethod.name}"
            )
        }.onFailure { XposedBridge.log("${MainHook.TAG} Battery draw hook error: $it") }

        // 2) Constructor -> attach listener installs the pill and the state receiver.
        XposedBridge.hookAllConstructors(batteryClass, object : XC_MethodHook() {
            override fun afterHookedMethod(param: MethodHookParam) {
                runCatching {
                    val view = param.thisObject as? View ?: return
                    view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: View) {
                            runCatching { installBatteryPill(v) }
                                .onFailure { XposedBridge.log("${MainHook.TAG} Battery pill install error: $it") }
                        }

                        override fun onViewDetachedFromWindow(v: View) {
                            runCatching {
                                pillByView.remove(v)
                                v.background = null
                            }.onFailure {
                                XposedBridge.log("${MainHook.TAG} Battery pill detach error: $it")
                            }
                        }
                    })
                }.onFailure { XposedBridge.log("${MainHook.TAG} Battery listener error: $it") }
            }
        })
        XposedBridge.log("${MainHook.TAG} Phase1 VivoBatteryMeterView hooked")
    }

    /** Finds onDraw/draw declared by the battery class chain, never android.view.View itself. */
    private fun findOwnDrawMethod(clazz: Class<*>): Method? {
        var current: Class<*>? = clazz
        while (current != null && current != View::class.java) {
            for (name in arrayOf("onDraw", "draw")) {
                try {
                    return current.getDeclaredMethod(name, Canvas::class.java)
                } catch (_: NoSuchMethodException) {
                }
            }
            current = current.superclass
        }
        return null
    }

    private fun installBatteryPill(view: View) {
        view.visibility = View.VISIBLE
        val pill = pillByView[view] ?: BatteryPillDrawable(view.resources.displayMetrics.density)
            .also { pillByView[view] = it }
        runCatching { (view as? ImageView)?.setImageDrawable(null) }
        runCatching {
            (view as? ViewGroup)?.let { group ->
                for (i in 0 until group.childCount) {
                    group.getChildAt(i)?.visibility = View.INVISIBLE
                }
            }
        }
        runCatching { view.background = null }
        pill.setDarkMode(view.resources.configuration.isNightModeActive)
        ensureBatteryReceiver(view.context)
        updateAllBatteryPills()
        view.invalidate()
        XposedBridge.log("${MainHook.TAG} Battery pill installed on ${view.javaClass.name}")
    }

    private fun ensureBatteryReceiver(context: Context) {
        if (batteryReceiverRegistered) return
        val app = context.applicationContext ?: context
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                runCatching { updateAllBatteryPills() }
                    .onFailure { XposedBridge.log("${MainHook.TAG} Battery receiver error: $it") }
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        val registered = runCatching {
            app.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        }.isSuccess || runCatching {
            app.registerReceiver(receiver, filter)
        }.isSuccess
        if (registered) {
            batteryReceiverRegistered = true
            XposedBridge.log("${MainHook.TAG} Battery receiver registered")
        } else {
            XposedBridge.log("${MainHook.TAG} Battery receiver registration failed")
        }
    }

    private fun updateAllBatteryPills() {
        if (pillByView.isEmpty()) return
        val anyView = synchronized(pillByView) { pillByView.keys.firstOrNull() } ?: return
        val ctx = anyView.context
        val percent = readBatteryPercent(ctx)
        val charging = readCharging(ctx)
        val powerSave = runCatching {
            ctx.getSystemService(PowerManager::class.java)?.isPowerSaveMode
        }.getOrNull() == true
        synchronized(pillByView) {
            for ((view, pill) in pillByView) {
                pill.setBatteryState(percent, charging, powerSave)
                view.invalidate()
            }
        }
    }

    private fun updateBattery(view: View, percentHint: Int) {
        val batteryView = findBatteryView(view) ?: return
        val pill = pillByView[batteryView] ?: return
        val percent = if (percentHint >= 0) percentHint else readBatteryPercent(batteryView.context)
        pill.setBatteryState(percent, readCharging(batteryView.context), readPowerSave(batteryView.context))
        batteryView.invalidate()
    }

    private fun readBatteryPercent(ctx: Context): Int = runCatching {
        ctx.getSystemService(BatteryManager::class.java)
            ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
    }.getOrNull()?.takeIf { it in 0..100 } ?: 100

    private fun readCharging(ctx: Context): Boolean {
        val status = runCatching {
            ctx.getSystemService(BatteryManager::class.java)
                ?.getIntProperty(BatteryManager.BATTERY_PROPERTY_STATUS)
        }.getOrNull() ?: -1
        return status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL
    }

    private fun readPowerSave(ctx: Context): Boolean = runCatching {
        ctx.getSystemService(PowerManager::class.java)?.isPowerSaveMode
    }.getOrNull() == true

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
