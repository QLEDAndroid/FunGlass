package dev.funglass.xposed.hooks

import android.content.res.XModuleResources
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.callbacks.XC_InitPackageResources
import de.robv.android.xposed.callbacks.XC_LoadPackage
import dev.funglass.xposed.MainHook
import dev.funglass.xposed.R

/**
 * Phase 1: Lightweight resource-level replacement of AOSP + Vivo status bar icons
 * using the bundled iOS 27 vector drawable kit (0..4 Wi-Fi & Signal, Alarm, DND, Bluetooth).
 */
object StatusBarIconsHook {

    private val wifiLevelMap = mapOf(
        0 to Pair(R.drawable.ios_ic_wifi_0, listOf("ic_wifi_signal_0", "stat_sys_wifi_signal_0", "vivo_stat_sys_wifi_signal_0")),
        1 to Pair(R.drawable.ios_ic_wifi_1, listOf("ic_wifi_signal_1", "stat_sys_wifi_signal_1", "vivo_stat_sys_wifi_signal_1")),
        2 to Pair(R.drawable.ios_ic_wifi_2, listOf("ic_wifi_signal_2", "stat_sys_wifi_signal_2", "vivo_stat_sys_wifi_signal_2")),
        3 to Pair(R.drawable.ios_ic_wifi_3, listOf("ic_wifi_signal_3", "stat_sys_wifi_signal_3", "vivo_stat_sys_wifi_signal_3")),
        4 to Pair(R.drawable.ios_ic_wifi_4, listOf("ic_wifi_signal_4", "stat_sys_wifi_signal_4", "vivo_stat_sys_wifi_signal_4"))
    )

    private val signalLevelMap = mapOf(
        0 to Pair(R.drawable.ios_ic_signal_0, listOf("ic_signal_cellular_0_4_bar", "stat_sys_signal_0", "vivo_stat_sys_signal_0")),
        1 to Pair(R.drawable.ios_ic_signal_1, listOf("ic_signal_cellular_1_4_bar", "stat_sys_signal_1", "vivo_stat_sys_signal_1")),
        2 to Pair(R.drawable.ios_ic_signal_2, listOf("ic_signal_cellular_2_4_bar", "stat_sys_signal_2", "vivo_stat_sys_signal_2")),
        3 to Pair(R.drawable.ios_ic_signal_3, listOf("ic_signal_cellular_3_4_bar", "stat_sys_signal_3", "vivo_stat_sys_signal_3")),
        4 to Pair(R.drawable.ios_ic_signal_4, listOf("ic_signal_cellular_4_4_bar", "stat_sys_signal_4", "vivo_stat_sys_signal_4"))
    )

    private val miscMap = listOf(
        Pair(R.drawable.ios_ic_alarm, listOf("stat_sys_alarm", "stat_sys_alarm_dim")),
        Pair(R.drawable.ios_ic_dnd, listOf("stat_sys_dnd", "stat_sys_zen_important", "stat_sys_zen_none")),
        Pair(R.drawable.ios_ic_bluetooth, listOf("stat_sys_data_bluetooth", "stat_sys_data_bluetooth_connected"))
    )

    fun initLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        // Phase 1B: Hook Vivo BatteryMeterView & Clock once [INSPECT] logs confirm exact class names.
    }

    fun initResources(
        resparam: XC_InitPackageResources.InitPackageResourcesParam,
        modulePath: String
    ) {
        val modRes = XModuleResources.createInstance(modulePath, resparam.res)

        fun replaceAll(names: List<String>, modDrawableId: Int) {
            for (name in names) {
                runCatching {
                    val resId = resparam.res.getIdentifier(name, "drawable", MainHook.SYSTEMUI_PKG)
                    if (resId != 0) {
                        resparam.res.setReplacement(MainHook.SYSTEMUI_PKG, "drawable", name, modRes.fwd(modDrawableId))
                        XposedBridge.log("${MainHook.TAG} Replaced drawable: $name")
                    }
                }.onFailure { XposedBridge.log("${MainHook.TAG} Drawable replace error: $it") }
            }
        }

        wifiLevelMap.values.forEach { (drawableId, names) -> replaceAll(names, drawableId) }
        signalLevelMap.values.forEach { (drawableId, names) -> replaceAll(names, drawableId) }
        miscMap.forEach { (drawableId, names) -> replaceAll(names, drawableId) }
    }
}
