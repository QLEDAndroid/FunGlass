package dev.funglass.xposed.kit

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.funglass.xposed.R
import de.robv.android.xposed.XposedBridge
import dev.funglass.xposed.MainHook

/**
 * Phase 2B: native iOS 27 Control Center view, built fully in code (no XML
 * inflation, so it drops into Vivo SystemUI without resource conflicts).
 *
 * Layout (1:1 iOS 27):
 *  - top: 2x2 connectivity glass squircle + 2x2 Now Playing glass squircle
 *  - middle: orientation lock + DND circular tiles, brightness + volume
 *    vertical Liquid Glass capsule sliders
 *  - bottom: flashlight / settings / calculator / camera circular quick actions
 *
 * All glass surfaces are [IosLiquidGlassDrawable] (AGSL RuntimeShader) on API
 * 33+; drawables are created once and cached in fields. onDraw/touch paths do
 * zero allocations (single cached Paint + RectF).
 */
class Ios27ControlCenterView(
    context: Context,
    private val moduleRes: Resources
) : FrameLayout(context) {

    private val density = resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * density + 0.5f).toInt()
    private val hostContext: Context = context

    private val airplane = CircleTile(R.drawable.ios_cc_airplane, GlassMode.BLUE)
    private val cellular = CircleTile(R.drawable.ios_cc_cellular, GlassMode.GREEN)
    private val wifi = CircleTile(R.drawable.ios_ic_wifi_4, GlassMode.BLUE)
    private val bluetooth = CircleTile(R.drawable.ios_ic_bluetooth, GlassMode.BLUE)
    private val orientationLock = CircleTile(R.drawable.ios_cc_lock, GlassMode.BLUE)
    private val dnd = CircleTile(R.drawable.ios_cc_moon, GlassMode.BLUE)
    private val flashlight = CircleTile(R.drawable.ios_cc_flashlight, GlassMode.BLUE)
    private val settingsTile = CircleTile(R.drawable.ios_cc_gear, GlassMode.DARK)
    private val calculator = CircleTile(R.drawable.ios_cc_calculator, GlassMode.DARK)
    private val camera = CircleTile(R.drawable.ios_cc_camera, GlassMode.DARK)

    private val mediaManager = context.getSystemService(MediaSessionManager::class.java)
    private val audio = context.getSystemService(AudioManager::class.java)
    private val cameraManager = context.getSystemService(CameraManager::class.java)
    private var mediaController: MediaController? = null
    private var mediaCallback: MediaController.Callback? = null
    private var torchOn: Boolean = false

    private val title = TextView(context).apply {
        setTextColor(0xFFFFFFFF.toInt())
        textSize = 14f
        maxLines = 1
        text = "Not Playing"
        isSingleLine = true
    }
    private val artist = TextView(context).apply {
        setTextColor(0xCCFFFFFF.toInt())
        textSize = 11f
        maxLines = 1
        text = " "
        isSingleLine = true
    }
    private val playPause = CircleTile(R.drawable.ios_cc_play, GlassMode.DARK, 44)

    private val brightness = Slider()
    private val volume = Slider()

    private inner class CircleTile(iconRes: Int, mode: GlassMode, sizeDp: Int = 56) : FrameLayout(this@Ios27ControlCenterView.hostContext) {
        private var glass: IosLiquidGlassDrawable? = null
        private val icon: ImageView
        var active = false

        init {
            val size = dp(sizeDp)
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                gravity = Gravity.CENTER
            }
            icon = ImageView(context).apply {
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
                runCatching {
                    setImageDrawable(moduleRes.getDrawable(iconRes, null)?.mutate())
                }
                scaleType = ImageView.ScaleType.FIT_CENTER
            }
            addView(icon)
            setOnTouchListener(BoundlessPress())
            rebuildBackground(this, mode, false, dp(28))
        }

        fun applyActive(on: Boolean) {
            active = on
            (background as? IosLiquidGlassDrawable)?.update(on)
            icon.alpha = if (on) 1f else 0.82f
        }

        override fun setOnClickListener(l: OnClickListener?) {
            val inner = OnClickListener {
                l?.onClick(it)
                // press highlight handled by state
            }
            super.setOnClickListener(inner)
        }
    }

    /** Consumes presses outside content bounds - keeps visual round squircle. */
    private inner class BoundlessPress : OnTouchListener {
        override fun onTouch(v: View, event: MotionEvent): Boolean {
            if (event.action == MotionEvent.ACTION_DOWN) {
                v.isPressed = true
                v.background?.state = PRESSED_STATE
            } else if (event.action == MotionEvent.ACTION_UP ||
                event.action == MotionEvent.ACTION_CANCEL
            ) {
                v.isPressed = false
                v.background?.state = EMPTY_STATE
            }
            return false
        }
    }

    private inner class Slider : View(this@Ios27ControlCenterView.hostContext) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xE6FFFFFF.toInt() }
        private val rect = RectF()
        var fraction = 0.5f
        var onFractionChange: (Float) -> Unit = {}

        init {
            layoutParams = LinearLayout.LayoutParams(0, dp(196), 1f)
            setWillNotDraw(false)
            rebuildBackground(this, GlassMode.DARK, false, dp(28))
            setOnTouchListener(BoundlessPress())
        }

        fun applyFraction(f: Float) {
            val clamped = f.coerceIn(0.02f, 1f)
            if (clamped == fraction) return
            fraction = clamped
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            val r = dp(24).toFloat()
            val inset = dp(8).toFloat()
            val bottom = height - inset
            val top = inset + (height - 2 * inset) * (1f - fraction)
            rect.set(inset, top, width - inset, bottom)
            canvas.drawRoundRect(rect, r, r, paint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    val f = 1f - (event.y / height.toFloat())
                    applyFraction(f)
                    onFractionChange(fraction)
                    return true
                }
                MotionEvent.ACTION_UP -> {
                    performClick()
                    return true
                }
            }
            return false
        }
    }

    private fun rebuildBackground(
        view: View,
        mode: GlassMode,
        active: Boolean,
        radiusPx: Int
    ) {
        val glass = if (Build.VERSION.SDK_INT >= 33) {
            runCatching { IosLiquidGlassDrawable(radiusPx.toFloat(), mode, active) }.getOrNull()
        } else null
        if (glass != null) {
            view.background = glass
        } else {
            view.background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = radiusPx.toFloat()
                setColor(if (active) Ios27Tokens.GLASS_ACTIVE_BLUE else Ios27Tokens.GLASS_INACTIVE_DARK)
            }
        }
    }

    init {
        setPadding(dp(16), dp(16), dp(16), dp(20))
        rebuildBackground(this, GlassMode.DARK, false, dp(30))

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        // --- top row: connectivity + now playing ---
        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(168)
            )
        }
        top.addView(squircle(connectivityContent()))
        top.addView(squircle(mediaContent()))

        // --- middle row: lock + dnd + vertical sliders ---
        val middle = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(196)
            )
        }
        val tiles = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1.1f)
        }
        tiles.addView(orientationLock)
        tiles.addView(dnd)
        middle.addView(tiles)
        brightness.onFractionChange = { f -> setBrightness(f) }
        volume.onFractionChange = { f -> setVolume(f) }
        volume.applyFraction(readVolumeFraction())
        middle.addView(brightness)
        middle.addView(volume)

        // --- bottom row: quick actions ---
        val bottomRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        listOf(flashlight, settingsTile, calculator, camera).forEach { bottomRow.addView(it) }
        (bottomRow.layoutParams as LinearLayout.LayoutParams).weight = 1f

        root.addView(top)
        root.addView(middle)
        root.addView(bottomRow)
        addView(root)

        wireConnectivity()
        wireMedia()
        wireQuickActions()
        refreshConnectivityStates()
        brightness.applyFraction(readBrightnessFraction())
    }

    private fun squircle(content: View): FrameLayout {
        val frame = FrameLayout(context)
        frame.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
        frame.setPadding(dp(14), dp(14), dp(14), dp(14))
        rebuildBackground(frame, GlassMode.DARK, false, dp(33))
        content.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        frame.addView(content)
        return frame
    }

    private fun connectivityContent(): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            addView(airplane)
            addView(cellular)
        })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            addView(wifi)
            addView(bluetooth)
        })
    }

    private fun mediaContent(): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        addView(title.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        })
        addView(artist.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { gravity = Gravity.CENTER_HORIZONTAL }
        })
        addView(LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
            addView(CircleTile(R.drawable.ios_cc_prev, GlassMode.DARK, 44).apply {
                setOnClickListener { mediaController?.transportControls?.skipToPrevious() }
            })
            addView(playPause.apply {
                setOnClickListener { togglePlayback() }
            })
            addView(CircleTile(R.drawable.ios_cc_next, GlassMode.DARK, 44).apply {
                setOnClickListener { mediaController?.transportControls?.skipToNext() }
            })
        })
    }

    private fun wireConnectivity() {
        airplane.setOnClickListener {
            runCatching {
                val on = Settings.Global.getInt(
                    context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0
                ) == 0
                Settings.Global.putInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, if (on) 1 else 0)
                context.sendBroadcast(Intent(Intent.ACTION_AIRPLANE_MODE_CHANGED).putExtra("state", on))
                airplane.applyActive(on)
            }
        }
        cellular.setOnClickListener {
            runCatching {
                val tm = context.getSystemService(TelephonyManager::class.java)
                val on = !(tm?.isDataEnabled ?: false)
                tm?.setDataEnabled(on)
                cellular.applyActive(on)
            }
        }
        wifi.setOnClickListener {
            runCatching {
                val wm = context.getSystemService(WifiManager::class.java)
                val on = !(wm?.isWifiEnabled ?: false)
                wm?.setWifiEnabled(on)
                wifi.applyActive(on)
            }
        }
        bluetooth.setOnClickListener {
            runCatching {
                val adapter = android.bluetooth.BluetoothAdapter.getDefaultAdapter()
                val on = !(adapter?.isEnabled ?: false)
                if (on) adapter?.enable() else adapter?.disable()
                bluetooth.applyActive(on)
            }
        }
        orientationLock.setOnClickListener {
            runCatching {
                val locked = Settings.System.getInt(
                    context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1
                ) == 0
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.ACCELEROMETER_ROTATION,
                    if (locked) 1 else 0
                )
                orientationLock.applyActive(!locked)
            }
        }
        dnd.setOnClickListener {
            runCatching {
                val nm = context.getSystemService(android.app.NotificationManager::class.java)
                val on = nm?.currentInterruptionFilter ==
                    android.app.NotificationManager.INTERRUPTION_FILTER_ALL
                nm?.setInterruptionFilter(
                    if (on) android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY
                    else android.app.NotificationManager.INTERRUPTION_FILTER_ALL
                )
                dnd.applyActive(on)
            }
        }
    }

    private fun refreshConnectivityStates() {
        runCatching {
            airplane.applyActive(Settings.Global.getInt(
                context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0
            ) == 1)
            cellular.applyActive(context.getSystemService(TelephonyManager::class.java)?.isDataEnabled == true)
            wifi.applyActive(context.getSystemService(WifiManager::class.java)?.isWifiEnabled == true)
            orientationLock.applyActive(Settings.System.getInt(
                context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 1
            ) == 0)
            dnd.applyActive(context.getSystemService(
                android.app.NotificationManager::class.java
            )?.currentInterruptionFilter != android.app.NotificationManager.INTERRUPTION_FILTER_ALL)
        }
    }

    private fun wireMedia() {
        val listener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            runCatching { bindMedia(controllers?.firstOrNull()) }
        }
        mediaCallback = object : MediaController.Callback() {
            override fun onPlaybackStateChanged(state: android.media.session.PlaybackState?) {
                runCatching { updateMediaPlayback(state) }
            }
            override fun onMetadataChanged(metadata: android.media.MediaMetadata?) {
                runCatching { updateMediaMetadata(metadata) }
            }
        }
        runCatching {
            mediaManager?.addOnActiveSessionsChangedListener(listener, null as ComponentName?)
            bindMedia(mediaManager?.getActiveSessions(null)?.firstOrNull())
        }.onFailure {
            XposedBridge.log("${MainHook.TAG} ERROR: CC media sessions: $it")
        }
    }

    private fun bindMedia(controller: MediaController?) {
        mediaCallback?.let { mediaController?.unregisterCallback(it) }
        mediaController = controller
        controller?.registerCallback(mediaCallback ?: return)
        updateMediaMetadata(controller?.metadata)
        updateMediaPlayback(controller?.playbackState)
    }

    private fun updateMediaMetadata(metadata: android.media.MediaMetadata?) {
        title.text = metadata
            ?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE)
            ?.takeIf { it.isNotBlank() } ?: "Not Playing"
        artist.text = metadata
            ?.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST)
            ?.takeIf { it.isNotBlank() } ?: " "
    }

    private fun updateMediaPlayback(state: android.media.session.PlaybackState?) {
        val playing = state?.state == android.media.session.PlaybackState.STATE_PLAYING
        playPause.applyActive(playing)
        runCatching {
            playPause.getChildAt(0)?.let { icon ->
                (icon as? ImageView)?.setImageDrawable(
                    moduleRes.getDrawable(
                        if (playing) R.drawable.ios_cc_pause else R.drawable.ios_cc_play, null
                    )?.mutate()
                )
            }
        }
    }

    private fun togglePlayback() {
        val c = mediaController ?: return
        val playing = c.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING
        runCatching {
            if (playing) c.transportControls.pause() else c.transportControls.play()
        }
    }

    private fun readBrightnessFraction(): Float = runCatching {
        val v = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
        v / 255f
    }.getOrDefault(0.5f)

    private fun setBrightness(f: Float) {
        runCatching {
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                (f * 255f + 0.5f).toInt().coerceIn(1, 255)
            )
        }
    }

    private fun readVolumeFraction(): Float = runCatching {
        val max = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
        val cur = audio?.getStreamVolume(AudioManager.STREAM_MUSIC) ?: 0
        cur / max.toFloat()
    }.getOrDefault(0.5f)

    private fun setVolume(f: Float) {
        runCatching {
            val max = audio?.getStreamMaxVolume(AudioManager.STREAM_MUSIC) ?: 15
            audio?.setStreamVolume(
                AudioManager.STREAM_MUSIC,
                (f * max + 0.5f).toInt().coerceIn(0, max),
                0
            )
        }
    }
    private fun wireQuickActions() {
        flashlight.setOnClickListener {
            toggleTorch()
        }
        settingsTile.setOnClickListener {
            runCatching {
                launch(Intent(android.provider.Settings.ACTION_SETTINGS))
            }
        }
        calculator.setOnClickListener {
            runCatching {
                resolveLaunchable("com.vivo.calculator")?.let { launch(it) }
            }
        }
        camera.setOnClickListener {
            runCatching {
                launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
            }
        }
    }

    private fun toggleTorch() {
        runCatching {
            val cm = cameraManager ?: return@runCatching
            val next = !torchOn
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id)
                    .get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return@runCatching
            cm.setTorchMode(cameraId, next)
            torchOn = next
            flashlight.applyActive(next)
        }
    }

    private fun launch(intent: Intent): Boolean = runCatching {
        val withFlags = intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val pm = context.packageManager
        if (withFlags.resolveActivity(pm) != null || withFlags.component != null) {
            context.startActivity(withFlags)
            true
        } else {
            false
        }
    }.getOrDefault(false)

    private fun resolveLaunchable(pkg: String): Intent? = runCatching {
        val pm = context.packageManager
        for (name in listOf(pkg, "com.google.android.calculator", "com.android.calculator2")) {
            pm.getLaunchIntentForPackage(name)?.let {
                return it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        null
    }.getOrDefault(null)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        runCatching {
            BackdropBlur.apply(this, dp(14))
            refreshConnectivityStates()
            volume.applyFraction(readVolumeFraction())
            brightness.applyFraction(readBrightnessFraction())
        }.onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC attach: $it") }
        XposedBridge.log("${MainHook.TAG} Ios27ControlCenterView attached")
    }

    override fun onDetachedFromWindow() {
        runCatching {
            mediaCallback?.let { mediaController?.unregisterCallback(it) }
            mediaController = null
        }.onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC detach: $it") }
        super.onDetachedFromWindow()
    }

    companion object {
        private val PRESSED_STATE = intArrayOf(android.R.attr.state_pressed)
        private val EMPTY_STATE = intArrayOf()
    }
}


