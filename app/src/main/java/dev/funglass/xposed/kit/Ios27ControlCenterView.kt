package dev.funglass.xposed.kit

import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import dev.funglass.xposed.R
import de.robv.android.xposed.XposedBridge
import dev.funglass.xposed.MainHook

/**
 * Phase 2C: native iOS 27 Control Center, 4-column Liquid Glass grid.
 *
 * Layout:
 *  - Row 1-2: Connectivity 2x2 squircle | Now Playing 2x2 squircle
 *  - Row 3-4: 2x2 circular toggles | Brightness capsule | Volume capsule
 *  - Row 5:   Settings / Calculator / Camera / Timer circular tiles
 *
 * No outer wrapper background: each module floats directly over the blurred
 * shade. Glass surfaces are [IosLiquidGlassDrawable] (AGSL) on API 33+, with a
 * GradientDrawable fallback. onDraw/onLayout paths perform zero allocations.
 */
class Ios27ControlCenterView(
    context: Context,
    private val moduleRes: Resources,
    private val topInsetPx: Int = 0
) : FrameLayout(context) {

    /** Fired by the top-right power button; the overlay shows the hint. */
    var onPowerHint: () -> Unit = {}

    private val density = resources.displayMetrics.density
    private fun dp(v: Int): Int = (v * density + 0.5f).toInt()
    private fun dpf(v: Int): Float = v * density

    private val airplane = CircleTile(R.drawable.ios_cc_airplane, GlassMode.BLUE)
    private val cellular = CircleTile(R.drawable.ios_cc_cellular, GlassMode.GREEN)
    private val wifi = CircleTile(R.drawable.ios_ic_wifi_4, GlassMode.BLUE)
    private val bluetooth = CircleTile(R.drawable.ios_ic_bluetooth, GlassMode.BLUE)
    private val orientationLock = CircleTile(R.drawable.ios_cc_rotate_lock, GlassMode.BLUE)
    private val dnd = CircleTile(R.drawable.ios_cc_moon, GlassMode.BLUE)
    private val flashlight = CircleTile(R.drawable.ios_cc_flashlight, GlassMode.BLUE)
    private val mirroring = CircleTile(R.drawable.ios_cc_mirror, GlassMode.DARK)
    private val settingsTile = CircleTile(R.drawable.ios_cc_gear, GlassMode.DARK)
    private val calculator = CircleTile(R.drawable.ios_cc_calculator, GlassMode.DARK)
    private val camera = CircleTile(R.drawable.ios_cc_camera, GlassMode.DARK)
    private val timer = CircleTile(R.drawable.ios_cc_timer, GlassMode.DARK)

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
    private val playPause = CircleTile(R.drawable.ios_cc_play, GlassMode.DARK, 40)

    private val brightness = Slider(R.drawable.ios_cc_sun)
    private val volume = Slider(R.drawable.ios_cc_speaker)

    init {
        setPadding(dp(16), topInsetPx + dp(12), dp(16), dp(4))
        clipChildren = false
        clipToPadding = false

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        // --- Header: iOS 27 + and power buttons below the status bar ---
        val headerRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(36)
            )
        }
        headerRow.addView(circleHeaderButton(R.drawable.ios_cc_plus, "Add control") {})
        headerRow.addView(View(context).apply {
            layoutParams = LinearLayout.LayoutParams(0, 1, 1f)
            isClickable = false
        })
        headerRow.addView(circleHeaderButton(R.drawable.ios_cc_power, "Power menu") {
            runCatching { onPowerHint() }
        })
        root.addView(headerRow)

        // --- Rows 1-2: connectivity (2 cols) | now playing (2 cols) ---
        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(160)
            )
        }
        top.addView(squircle(connectivityContent(), endMargin = dp(12)))
        top.addView(squircle(mediaContent()))
        root.addView(top)

        // --- Rows 3-4: 2x2 toggles (2 cols) | brightness | volume ---
        val middle = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(196)
            ).apply { topMargin = dp(12) }
        }
        middle.addView(toggleGrid().apply {
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 2f)
                .apply { marginEnd = dp(12) }
        })
        brightness.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.MATCH_PARENT, 1f
        ).apply { marginEnd = dp(12) }
        volume.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.MATCH_PARENT, 1f
        )
        brightness.onFractionChange = { f -> setBrightness(f) }
        volume.onFractionChange = { f -> setVolume(f) }
        middle.addView(brightness)
        middle.addView(volume)
        root.addView(middle)

        // --- Row 5: four circular quick actions spanning all 4 columns ---
        val bottomRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(76)
            ).apply { topMargin = dp(12) }
        }
        val actions = listOf(settingsTile, calculator, camera, timer)
        actions.forEachIndexed { i, tile ->
            bottomRow.addView(FrameLayout(context).apply {
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    .apply {
                        marginStart = if (i == 0) 0 else dp(6)
                        marginEnd = if (i == actions.lastIndex) 0 else dp(6)
                    }
                addView(tile.apply {
                    layoutParams = FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER)
                })
            })
        }
        root.addView(bottomRow)
        addView(root)

        wireConnectivity()
        wireMedia()
        wireQuickActions()
        refreshConnectivityStates()
    }

    /** Fixed measured height so Vivo's shade never reserves a shorter stock panel. */
    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        if (View.MeasureSpec.getMode(heightMeasureSpec) != View.MeasureSpec.EXACTLY) {
            setMeasuredDimension(measuredWidth, dp(CONTENT_HEIGHT_DP) + topInsetPx)
        }
    }

    private fun squircle(content: View, startMargin: Int = 0, endMargin: Int = 0): FrameLayout {
        val frame = FrameLayout(context)
        frame.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.MATCH_PARENT, 2f
        ).apply {
            marginStart = startMargin
            marginEnd = endMargin
        }
        frame.setPadding(dp(12), dp(12), dp(12), dp(12))
        rebuildBackground(frame, GlassMode.DARK, false, dp(28))
        content.layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        frame.addView(content)
        return frame
    }

    private fun toggleGrid(): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(toggleRow(orientationLock, dnd))
        addView(toggleRow(flashlight, mirroring).apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp(12)
        })
    }

    private fun toggleRow(a: CircleTile, b: CircleTile): View = LinearLayout(context).apply {
        orientation = LinearLayout.HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
        )
        addView(toggleCell(a, gapEnd = dp(12)))
        addView(toggleCell(b))
    }

    private fun toggleCell(tile: CircleTile, gapEnd: Int = 0): View = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            .apply { marginEnd = gapEnd }
        addView(tile.apply {
            layoutParams = FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER)
        })
    }

    private fun connectivityContent(): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        addView(connectivityRow(airplane, cellular))
        addView(connectivityRow(wifi, bluetooth).apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp(10)
        })
    }

    private fun connectivityRow(a: CircleTile, b: CircleTile): View =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            addView(connectivityCell(a, gapEnd = dp(10)))
            addView(connectivityCell(b))
        }

    private fun connectivityCell(tile: CircleTile, gapEnd: Int = 0): View = FrameLayout(context).apply {
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
            .apply { marginEnd = gapEnd }
        addView(tile.apply {
            layoutParams = FrameLayout.LayoutParams(dp(54), dp(54), Gravity.CENTER)
        })
    }
    private fun mediaContent(): View = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        gravity = Gravity.CENTER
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
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
            addView(CircleTile(R.drawable.ios_cc_prev, GlassMode.DARK, 38).apply {
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply {
                    marginEnd = dp(8)
                }
                setOnClickListener { mediaController?.transportControls?.skipToPrevious() }
            })
            addView(playPause.apply {
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                setOnClickListener { togglePlayback() }
            })
            addView(CircleTile(R.drawable.ios_cc_next, GlassMode.DARK, 38).apply {
                layoutParams = LinearLayout.LayoutParams(dp(38), dp(38)).apply {
                    marginStart = dp(8)
                }
                setOnClickListener { mediaController?.transportControls?.skipToNext() }
            })
        })
    }

    private inner class CircleTile(
        iconRes: Int,
        mode: GlassMode,
        sizeDp: Int = 56
    ) : FrameLayout(this@Ios27ControlCenterView.context) {
        private var active = false
        private val icon: ImageView

        init {
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)).apply {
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
            rebuildBackground(this, mode, false, dp(sizeDp / 2))
        }

        fun applyActive(on: Boolean) {
            active = on
            (background as? IosLiquidGlassDrawable)?.update(on)
            icon.alpha = if (on) 1f else 0.82f
        }

        override fun setOnClickListener(l: OnClickListener?) {
            super.setOnClickListener(OnClickListener { l?.onClick(it) })
        }
    }

    /**
     * Consumes presses outside content bounds - keeps the round squircle hit
     * target - and adds a subtle iOS spring scale-down/up for tiles.
     */
    private inner class BoundlessPress(private val spring: Boolean = true) : OnTouchListener {
        override fun onTouch(v: View, event: MotionEvent): Boolean {
            runCatching {
                if (event.action == MotionEvent.ACTION_DOWN) {
                    v.isPressed = true
                    v.background?.state = PRESSED_STATE
                    if (spring) {
                        v.animate().cancel()
                        v.animate().scaleX(0.9f).scaleY(0.9f).setDuration(90).start()
                    }
                } else if (event.action == MotionEvent.ACTION_UP ||
                    event.action == MotionEvent.ACTION_CANCEL
                ) {
                    v.isPressed = false
                    v.background?.state = EMPTY_STATE
                    if (spring) {
                        v.animate().cancel()
                        v.animate().scaleX(1f).scaleY(1f).setDuration(180)
                            .setInterpolator(OvershootInterpolator(1.7f))
                            .start()
                    }
                }
            }.onFailure {
                XposedBridge.log("${MainHook.TAG} ERROR: CC press feedback: $it")
            }
            return false
        }
    }

    /**
     * Vertical Liquid Glass capsule slider. Active fill rises from the bottom
     * edge and is clipped by the capsule path, so it stays a continuous liquid
     * column instead of a detached oval. Icon sits near the bottom and flips
     * dark/white depending on whether the fill has reached it.
     */
    private inner class Slider(iconRes: Int) : View(this@Ios27ControlCenterView.context) {
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xE6FFFFFF.toInt()
        }
        private val clip = Path()
        private val rect = RectF()
        private val icon: android.graphics.drawable.Drawable? =
            runCatching { moduleRes.getDrawable(iconRes, null)?.mutate() }.getOrNull()
        private val iconSize = dp(22)
        private var fraction = 0.5f
        private var iconDark = false
        var onFractionChange: (Float) -> Unit = {}

        init {
            setWillNotDraw(false)
            rebuildBackground(this, GlassMode.DARK, false, dp(28))
            setOnTouchListener(BoundlessPress(spring = false))
        }

        fun applyFraction(f: Float) {
            val clamped = f.coerceIn(0.02f, 1f)
            if (clamped == fraction) return
            fraction = clamped
            invalidate()
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            clip.reset()
            clip.addRoundRect(
                RectF(0f, 0f, w.toFloat(), h.toFloat()),
                dpf(28), dpf(28),
                Path.Direction.CW
            )
        }

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val fillTop = h * (1f - fraction)
            canvas.save()
            canvas.clipPath(clip)
            canvas.drawRect(0f, fillTop, w, h, fillPaint)
            canvas.restore()

            val d = icon ?: return
            val left = (w - iconSize) / 2f
            val top = h - dpf(20) - iconSize
            d.setBounds(left.toInt(), top.toInt(), (left + iconSize).toInt(), (top + iconSize).toInt())
            val dark = fillTop <= top + iconSize / 2f
            if (dark != iconDark) {
                iconDark = dark
                runCatching { d.setTint(if (dark) 0xFF111111.toInt() else 0xFFFFFFFF.toInt()) }
            }
            d.draw(canvas)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                    parent?.requestDisallowInterceptTouchEvent(true)
                    val f = 1f - (event.y / height.toFloat())
                    applyFraction(f)
                    onFractionChange(fraction)
                    return true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    parent?.requestDisallowInterceptTouchEvent(false)
                    if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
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
        mirroring.setOnClickListener {
            runCatching {
                launch(Intent(Settings.ACTION_CAST_SETTINGS))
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
            mediaManager?.addOnActiveSessionsChangedListener(listener, null as android.content.ComponentName?)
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
        flashlight.setOnClickListener { toggleTorch() }
        settingsTile.setOnClickListener {
            runCatching { launch(Intent(Settings.ACTION_SETTINGS)) }
        }
        calculator.setOnClickListener {
            runCatching { resolveLaunchable("com.vivo.calculator")?.let { launch(it) } }
        }
        camera.setOnClickListener {
            runCatching { launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)) }
        }
        timer.setOnClickListener {
            runCatching {
                val direct = launch(Intent(AlarmClock.ACTION_SHOW_ALARMS))
                if (!direct) {
                    resolveLaunchable("com.vivo.deskclock")?.let { launch(it) }
                }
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
        for (name in listOf(pkg, "com.google.android.calculator", "com.android.calculator2",
                "com.android.deskclock", "com.google.android.deskclock")) {
            pm.getLaunchIntentForPackage(name)?.let {
                return it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        null
    }.getOrDefault(null)

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        runCatching {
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

    private fun circleHeaderButton(iconRes: Int, description: String, onClick: () -> Unit): View {
        val frame = FrameLayout(context).apply {
            contentDescription = description
            isClickable = true
            isFocusable = true
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(36))
        }
        frame.addView(CircleTile(iconRes, GlassMode.DARK, 34).apply {
            layoutParams = FrameLayout.LayoutParams(dp(34), dp(34), Gravity.CENTER)
        })
        frame.setOnClickListener { runCatching { onClick() } }
        return frame
    }

    /** Re-reads live system state; called every time the overlay opens. */
    fun refreshFromSystem() {
        runCatching {
            refreshConnectivityStates()
            volume.applyFraction(readVolumeFraction())
            brightness.applyFraction(readBrightnessFraction())
        }.onFailure { XposedBridge.log("${MainHook.TAG} ERROR: CC refresh: $it") }
    }

    companion object {
        private const val CONTENT_HEIGHT_DP = 464
        private val PRESSED_STATE = intArrayOf(android.R.attr.state_pressed)
        private val EMPTY_STATE = intArrayOf()
    }
}

