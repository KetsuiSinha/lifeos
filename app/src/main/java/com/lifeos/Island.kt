package com.lifeos

import android.animation.ValueAnimator
import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.media.session.MediaController
import android.media.session.PlaybackState
import android.os.*
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.view.*
import android.view.animation.OvershootInterpolator
import android.widget.*

class Island : NotificationListenerService() {
    private var root: FrameLayout? = null
    private var open = false
    private var last: StatusBarNotification? = null
    private val notificationStack = LinkedHashMap<String, StatusBarNotification>()
    private lateinit var lp: WindowManager.LayoutParams
    private lateinit var small: ImageView
    private lateinit var dot: TextView
    private lateinit var full: LinearLayout
    private lateinit var art: ImageView
    private lateinit var title: TextView
    private lateinit var sub: TextView
    private lateinit var bar: SeekBar
    private lateinit var music: LinearLayout
    private lateinit var alert: LinearLayout
    private var islandBackground: GradientDrawable? = null
    private var appearAnimator: ValueAnimator? = null
    private val handler = Handler(Looper.getMainLooper())
    private var observedController: MediaController? = null
    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) { show() }
        override fun onMetadataChanged(metadata: MediaMetadata?) { show() }
    }
    private val sessionsChanged = MediaSessionManager.OnActiveSessionsChangedListener { show() }
    private var sessionsListenerRegistered = false
    private val tick = object : Runnable { override fun run() { show(); if (open) handler.postDelayed(this, 1000) } }

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun wm() = getSystemService(WindowManager::class.java)
    private fun rule(pkg: String): String =
        getSharedPreferences("island_rules", MODE_PRIVATE).getString(pkg, "full") ?: "full"
    private fun priority(pkg: String): Int = when (getSharedPreferences("island_priority", MODE_PRIVATE).getString(pkg, "normal")) {
        "high" -> 0
        "low" -> 2
        else -> 1
    }
    private fun media() = getSystemService(MediaSessionManager::class.java)
        .getActiveSessions(ComponentName(this, Island::class.java))
        .firstOrNull { rule(it.packageName) != "blocked" }
    private fun line(size: Float, color: Int) = TextView(this).apply { textSize = size; setTextColor(color); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
    private fun row() = LinearLayout(this).apply { gravity = Gravity.CENTER }
    private fun LinearLayout.button(t: String, run: () -> Unit) = addView(line(22f, Color.WHITE).apply {
        text = t; gravity = Gravity.CENTER; setOnClickListener { run(); handler.postDelayed({ show() }, 200) }
    }, LinearLayout.LayoutParams(0, px(48), 1f))
    private fun round(v: ImageView) = v.apply {
        scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true
        background = GradientDrawable().apply { setColor(0xFF2C2C2E.toInt()); cornerRadius = px(12).toFloat() }
    }

    private var power = ""
    private var receiversRegistered = false
    private var waveFrame = 0
    private var waterDue = false
    private var lowBattery = false
    private var callPulse: ValueAnimator? = null
    private val waterReminder = object : Runnable { override fun run() {
        val prefs = getSharedPreferences("lifeos_features", MODE_PRIVATE)
        if (!prefs.getBoolean("water_reminders_enabled", false)) return
        waterDue = true; show()
    } }
    private val islandRefresh = object : Runnable { override fun run() {
        show()
        val playing = runCatching { media()?.playbackState?.state == PlaybackState.STATE_PLAYING }.getOrDefault(false)
        if (playing || getSharedPreferences("lifeos_features", MODE_PRIVATE).getBoolean("lifeos_timer_running", false)) handler.postDelayed(this, 1000L)
    } }
    private var focusOverlay: FrameLayout? = null
    private var focusEndElapsed = 0L
    private var focusLabel: TextView? = null
    private val focusTick = object : Runnable {
        override fun run() {
            val left = focusEndElapsed - SystemClock.elapsedRealtime()
            if (left <= 0L) { endFocus(); return }
            val mins = left / 60000L
            val secs = (left % 60000L) / 1000L
            focusLabel?.text = String.format("%02d:%02d remaining", mins, secs)
            handler.postDelayed(this, 1000)
        }
    }
    private val modeReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) {
            when (i.action) {
                "com.lifeos.GAMING_MODE_CHANGED" -> {
                    val enabled = i.getBooleanExtra("enabled", false)
                    root?.visibility = if (enabled || isLandscape()) View.GONE else View.VISIBLE
                    if (enabled) handler.removeCallbacks(tick) else show()
                }
                "com.lifeos.FOCUS_MODE_CHANGED" -> {
                    if (i.getBooleanExtra("enabled", false)) startFocus(i.getIntExtra("minutes", 45)) else endFocus()
                }
                "com.lifeos.WATER_SETTINGS_CHANGED" -> scheduleWaterReminder()
                "com.lifeos.TIMER_CHANGED" -> { handler.removeCallbacks(islandRefresh); handler.post(islandRefresh); show() }
            }
        }
    }
    private val battery = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) {
            val level = i.getIntExtra("level", 0)
            val now = "$level ${i.getIntExtra("plugged", 0)}"
            lowBattery = level in 1..19
            if (now != power) { power = now; refreshWidgets(c); show(); if (::dot.isInitialized && (now.endsWith(" 1") || now.endsWith(" 2"))) { dot.text = "⚡"; dot.animate().alpha(0.25f).setDuration(450).withEndAction { dot.animate().alpha(1f).setDuration(450).start() }.start() } }
        }
    }

    private fun isLandscape(): Boolean =
        resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        if (newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE) {
            // Hide the entire overlay in landscape and collapse any expanded state.
            handler.removeCallbacks(tick)
            open = false
            root?.visibility = View.GONE
            if (::full.isInitialized) full.visibility = View.GONE
            if (::small.isInitialized) small.visibility = View.VISIBLE
            if (::dot.isInitialized) dot.visibility = View.VISIBLE
        } else if (newConfig.orientation == Configuration.ORIENTATION_PORTRAIT) {
            if (root == null) {
                onListenerConnected()
            } else {
                val gaming = getSharedPreferences("lifeos_features", MODE_PRIVATE).getBoolean("gaming_mode", false)
                root?.visibility = if (gaming || focusOverlay != null) View.GONE else View.VISIBLE
                show()
            }
        }
    }

    private fun enforceIslandOnlyMode() {
        val prefs = getSharedPreferences("lifeos_features", MODE_PRIVATE)
        if (!prefs.getBoolean("island_only_mode", false)) return
        val manager = getSystemService(android.app.NotificationManager::class.java)
        if (manager.isNotificationPolicyAccessGranted) {
            runCatching { manager.setInterruptionFilter(android.app.NotificationManager.INTERRUPTION_FILTER_NONE) }
        }
    }

    override fun onListenerConnected() {
        enforceIslandOnlyMode()
        if (isLandscape()) return
        if (!receiversRegistered) {
            registerReceiver(battery, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
            val modeFilter = android.content.IntentFilter().apply { addAction("com.lifeos.GAMING_MODE_CHANGED"); addAction("com.lifeos.FOCUS_MODE_CHANGED"); addAction("com.lifeos.WATER_SETTINGS_CHANGED"); addAction("com.lifeos.TIMER_CHANGED") }
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(modeReceiver, modeFilter, android.content.Context.RECEIVER_NOT_EXPORTED)
            else registerReceiver(modeReceiver, modeFilter)
            receiversRegistered = true
        }
        if (!sessionsListenerRegistered) {
            runCatching {
                getSystemService(MediaSessionManager::class.java).addOnActiveSessionsChangedListener(
                    sessionsChanged, ComponentName(this, Island::class.java), handler
                )
                sessionsListenerRegistered = true
            }
        }
        if (root != null || !Settings.canDrawOverlays(this)) return
        runCatching { activeNotifications?.forEach { item -> rememberNotification(item) } }
        selectCurrentNotification()
        small = round(ImageView(this)); dot = line(14f, 0xFF32D74B.toInt()); art = round(ImageView(this))
        title = line(16f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD }; sub = line(14f, 0xFF98989F.toInt())
        bar = SeekBar(this).apply {
            max = 1000
            progressTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            thumbTintList = android.content.res.ColorStateList.valueOf(0xFF65C98B.toInt())
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) media()?.let { controller ->
                        val duration = controller.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
                        if (duration > 0L) controller.transportControls.seekTo(duration * progress / 1000L)
                    }
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) { handler.removeCallbacks(tick) }
                override fun onStopTrackingTouch(seekBar: SeekBar?) { handler.postDelayed(tick, 250) }
            })
        }
        music = row().apply {
            button("⏮\uFE0E") { media()?.transportControls?.skipToPrevious() }
            button("⏯\uFE0E") { media()?.let { if (it.playbackState?.state == PlaybackState.STATE_PLAYING) it.transportControls.pause() else it.transportControls.play() } }
            button("⏭\uFE0E") { media()?.transportControls?.skipToNext() }
        }
        alert = row().apply {
            button(if (waterDue && last == null) "Log water" else "Open notification") {
                openCurrentNotification()
            }
            button("Snooze") {
                val item = last
                if (item != null) {
                    notificationStack.remove(item.key)
                    selectCurrentNotification(); show(); cancelNotification(item.key)
                    val mins = getSharedPreferences("lifeos_features", MODE_PRIVATE).getInt("snooze_minutes", 15).coerceIn(1, 240)
                    handler.postDelayed({ notificationStack[item.key] = item; selectCurrentNotification(); show() }, mins * 60_000L)
                }
            }
            button("Next") { cycleNotification() }
            button("Dismiss") { last?.let { item -> notificationStack.remove(item.key); cancelNotification(item.key) }; selectCurrentNotification(); show() }
        }
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(14), 0, 0, 0); addView(title); addView(sub) }
        val head = row().apply { addView(art, px(58), px(58)); addView(words, LinearLayout.LayoutParams(0, -2, 1f)) }
        full = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(px(22), px(22), px(22), px(10))
            addView(head); addView(bar, -1, px(24)); addView(music); addView(alert)
        }
        islandBackground = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF202329.toInt(), 0xFF08090B.toInt())).apply { cornerRadius = px(18).toFloat(); setStroke(px(1), 0xFF3A3D45.toInt()) }
        root = FrameLayout(this).apply {
            background = islandBackground
            clipToOutline = true
            addView(full)
            addView(small, FrameLayout.LayoutParams(px(24), px(24), Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = px(7) })
            addView(dot, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = px(12) })
            setOnClickListener { toggle() }
        }
        lp = WindowManager.LayoutParams(px(126), px(37), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = px(4) }
        wm().addView(root, lp)
        // Start hidden; show() reveals it only for an eligible notification or active media,
        // allowing the same circular-to-pill entrance animation on service startup.
        root?.visibility = View.GONE
        if (getSharedPreferences("lifeos_features", MODE_PRIVATE).getBoolean("focus_active", false)) startFocus(getSharedPreferences("lifeos_features", MODE_PRIVATE).getInt("focus_minutes", 45))
        scheduleWaterReminder()
        handler.removeCallbacks(islandRefresh); handler.post(islandRefresh)
        show()
    }

    private fun scheduleWaterReminder() {
        handler.removeCallbacks(waterReminder)
        val prefs = getSharedPreferences("lifeos_features", MODE_PRIVATE)
        if (!prefs.getBoolean("water_reminders_enabled", false)) { waterDue = false; return }
        val interval = prefs.getInt("water_interval_minutes", 60).coerceIn(15, 240)
        val next = prefs.getLong("water_next_at", 0L).let { if (it <= System.currentTimeMillis()) System.currentTimeMillis() + interval * 60_000L else it }
        prefs.edit().putLong("water_next_at", next).apply()
        handler.postDelayed(waterReminder, (next - System.currentTimeMillis()).coerceAtLeast(1000L))
    }

    private fun startFocus(minutes: Int) {
        if (!Settings.canDrawOverlays(this)) return
        if (focusOverlay != null) return
        handler.removeCallbacks(tick)
        root?.visibility = View.GONE
        focusEndElapsed = SystemClock.elapsedRealtime() + minutes.coerceIn(1, 240) * 60000L
        val bg = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xFF191B20.toInt(), 0xFF090A0C.toInt())).apply { setStroke(px(1), 0xFF343740.toInt()) }
        val heading = TextView(this).apply { text = "FOCUS MODE"; textSize = 13f; letterSpacing = .18f; setTextColor(0xFF65C98B.toInt()); gravity = Gravity.CENTER }
        val title = TextView(this).apply { text = "Stay with one thing."; textSize = 30f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); gravity = Gravity.CENTER }
        focusLabel = TextView(this).apply { textSize = 18f; setTextColor(0xFF92939B.toInt()); gravity = Gravity.CENTER }
        val close = TextView(this).apply {
            text = "END FOCUS"; textSize = 14f; typeface = Typeface.DEFAULT_BOLD; setTextColor(0xFF101114.toInt()); gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(0xFFE9EAEC.toInt()); cornerRadius = px(18).toFloat() }
            setPadding(px(28), px(16), px(28), px(16)); setOnClickListener { endFocus() }
        }
        focusOverlay = FrameLayout(this).apply {
            background = bg
            val column = LinearLayout(this@Island).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(px(28), px(28), px(28), px(28))
                addView(heading, LinearLayout.LayoutParams(-1, -2)); addView(title, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(24) })
                addView(focusLabel, LinearLayout.LayoutParams(-1, -2).apply { topMargin = px(16) })
                addView(close, LinearLayout.LayoutParams(-2, -2).apply { topMargin = px(48); gravity = Gravity.CENTER })
            }
            addView(column, FrameLayout.LayoutParams(-1, -1))
        }
        val focusLp = WindowManager.LayoutParams(-1, -1, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; softInputMode = WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN }
        try {
            wm().addView(focusOverlay, focusLp)
        } catch (_: Exception) {
            focusOverlay = null
            root?.visibility = View.VISIBLE
            return
        }
        handler.removeCallbacks(focusTick); focusTick.run()
    }

    private fun endFocus() {
        handler.removeCallbacks(focusTick)
        focusOverlay?.let { runCatching { wm().removeView(it) } }
        focusOverlay = null; focusLabel = null
        getSharedPreferences("lifeos_features", MODE_PRIVATE).edit().putBoolean("focus_active", false).apply()
        val gaming = getSharedPreferences("lifeos_features", MODE_PRIVATE).getBoolean("gaming_mode", false)
        root?.visibility = if (gaming || isLandscape()) View.GONE else View.VISIBLE
        show()
    }

    /** Morphs the app icon from a compact circular chip into the normal Island pill. */
    private fun animateIslandIn() {
        val view = root ?: return
        if (!::lp.isInitialized || appearAnimator?.isRunning == true) return
        appearAnimator?.cancel()
        open = false
        full.visibility = View.GONE
        small.visibility = View.VISIBLE
        dot.visibility = View.VISIBLE
        dot.alpha = 0f
        small.alpha = 1f
        val startW = px(42)
        val startH = px(42)
        val endW = px(126)
        val endH = px(37)
        lp.width = startW
        lp.height = startH
        val iconParams = small.layoutParams as FrameLayout.LayoutParams
        iconParams.marginStart = px(9)
        small.layoutParams = iconParams
        islandBackground?.cornerRadius = px(21).toFloat()
        view.alpha = 0.82f
        view.scaleX = 0.86f
        view.scaleY = 0.86f
        view.visibility = View.VISIBLE
        runCatching { wm().updateViewLayout(view, lp) }

        appearAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 430L
            interpolator = OvershootInterpolator(0.72f)
            addUpdateListener { animator ->
                val raw = animator.animatedValue as Float
                val f = raw.coerceIn(0f, 1f)
                lp.width = startW + ((endW - startW) * f).toInt()
                lp.height = startH + ((endH - startH) * f).toInt()
                islandBackground?.cornerRadius = px(21).toFloat() + ((px(18) - px(21)) * f)
                iconParams.marginStart = px(9) + ((px(7) - px(9)) * f).toInt()
                small.layoutParams = iconParams
                view.alpha = 0.82f + (0.18f * f)
                view.scaleX = 0.86f + (0.14f * f)
                view.scaleY = 0.86f + (0.14f * f)
                dot.alpha = ((f - 0.55f) / 0.45f).coerceIn(0f, 1f)
                runCatching { wm().updateViewLayout(view, lp) }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    lp.width = endW
                    lp.height = endH
                    islandBackground?.cornerRadius = px(18).toFloat()
                    iconParams.marginStart = px(7)
                    small.layoutParams = iconParams
                    dot.alpha = 1f
                    runCatching { wm().updateViewLayout(view, lp) }
                }
            })
            start()
        }
    }

    private fun toggle() {
        open = !open
        full.visibility = if (open) View.VISIBLE else View.GONE
        full.alpha = 0f; full.animate().alpha(1f).setStartDelay(100).start()
        small.visibility = if (open) View.GONE else View.VISIBLE; dot.visibility = small.visibility
        val w = lp.width; val h = lp.height
        val toW = if (open) minOf(px(370), resources.displayMetrics.widthPixels - px(16)) else px(126)
        val toH = if (open) px(188) else px(37)
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 380; interpolator = OvershootInterpolator(0.9f)
            addUpdateListener { a -> val f = a.animatedValue as Float
                lp.width = w + ((toW - w) * f).toInt(); lp.height = h + ((toH - h) * f).toInt()
                root?.let { wm().updateViewLayout(it, lp) } }
        }.start()
        handler.removeCallbacks(tick); tick.run()
    }

    private fun show() {
        if (root == null || focusOverlay != null || getSharedPreferences("lifeos_features", MODE_PRIVATE).getBoolean("gaming_mode", false)) return
        val n = last
        val c = media()
        if (observedController?.sessionToken != c?.sessionToken) {
            runCatching { observedController?.unregisterCallback(controllerCallback) }
            observedController = c
            runCatching { observedController?.registerCallback(controllerCallback, handler) }
        }
        val meta = c?.metadata
        val state = c?.playbackState
        val isPlaying = state?.state == PlaybackState.STATE_PLAYING
        val icon = n?.let { runCatching { packageManager.getApplicationIcon(it.packageName) }.getOrNull() }
        val mediaIcon = c?.let { runCatching { packageManager.getApplicationIcon(it.packageName) }.getOrNull() }
        val cover = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        val category = n?.notification?.category.orEmpty()
        val isCall = n != null && (category == android.app.Notification.CATEGORY_CALL || n.packageName.contains("dialer", true) || n.packageName.contains("phone", true))
        val isMessage = n != null && (category == android.app.Notification.CATEGORY_MESSAGE || category == "msg" || n.packageName.contains("messag", true) || n.packageName.contains("sms", true))
        val features = getSharedPreferences("lifeos_features", MODE_PRIVATE)
        val timerRunning = features.getBoolean("lifeos_timer_running", false) && features.getLong("lifeos_timer_started_at", 0L) > 0L
        val timerElapsed = if (timerRunning) ((System.currentTimeMillis() - features.getLong("lifeos_timer_started_at", 0L)).coerceAtLeast(0L) / 1000L) else 0L
        if (n != null) {
            if (isCall) { art.setImageResource(android.R.drawable.sym_action_call); small.setImageResource(android.R.drawable.sym_action_call) }
            else if (isMessage) { art.setImageResource(android.R.drawable.sym_action_email); small.setImageResource(android.R.drawable.sym_action_email) }
            else { art.setImageDrawable(icon); small.setImageDrawable(icon) }
            title.text = (if (isCall) "☎  " else if (isMessage) "✉  " else "") + (n.notification.extras.getCharSequence("android.title") ?: if (isCall) "Incoming call" else if (isMessage) "New message" else "Notification")
            val detail = n.notification.extras.getCharSequence("android.text") ?: n.packageName
            val kind = when {
                isCall -> "Incoming call"
                isMessage -> "New SMS / message"
                category == android.app.Notification.CATEGORY_NAVIGATION -> "Navigation"
                category == android.app.Notification.CATEGORY_ALARM -> "Alarm"
                category == android.app.Notification.CATEGORY_EVENT -> "Event"
                category == android.app.Notification.CATEGORY_TRANSPORT -> "Media activity"
                category == android.app.Notification.CATEGORY_PROGRESS -> "In progress"
                else -> "Notification"
            }
            val timerSuffix = if (timerRunning) " · Timer %02d:%02d".format(java.util.Locale.US, timerElapsed / 60L, timerElapsed % 60L) else ""
            val waterSuffix = if (waterDue) " · Water reminder" else ""
            sub.text = "$kind · $detail$timerSuffix$waterSuffix"
            val compact = rule(n.packageName) == "compact"
            alert.visibility = if (compact) View.GONE else View.VISIBLE
        } else {
            art.setImageBitmap(cover)
            if (mediaIcon != null) small.setImageDrawable(mediaIcon) else small.setImageBitmap(cover)
            title.text = meta?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "All quiet"
            val audioManager = getSystemService(android.media.AudioManager::class.java)
            val connected = audioManager.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).any { it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == android.media.AudioDeviceInfo.TYPE_BLUETOOTH_SCO || (Build.VERSION.SDK_INT >= 31 && it.type == android.media.AudioDeviceInfo.TYPE_BLE_HEADSET) }
            val charging = power.substringAfter(" ", "0").toIntOrNull()?.let { it != 0 } == true
            sub.text = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: when { charging -> "⚡ Charging"; connected -> "♫ Bluetooth audio connected"; else -> "" }
        }
        if (n == null && timerRunning) {
            title.text = "Timer active"
            sub.text = String.format(java.util.Locale.US, "%02d:%02d elapsed", timerElapsed / 60L, timerElapsed % 60L) + if (waterDue) " · Water reminder" else ""
            small.setImageResource(android.R.drawable.ic_lock_idle_alarm)
            art.setImageResource(android.R.drawable.ic_lock_idle_alarm)
        } else if (n == null && waterDue) {
            title.text = "Water reminder"
            sub.text = "Time to hydrate · tap to open LifeOS"
            small.setImageResource(android.R.drawable.ic_menu_info_details)
            art.setImageResource(android.R.drawable.ic_menu_info_details)
        }
        if (isCall) {
            if (callPulse?.isRunning != true) {
                callPulse?.cancel()
                callPulse = ValueAnimator.ofFloat(1f, 1.16f).apply {
                    duration = 520L; repeatMode = ValueAnimator.REVERSE; repeatCount = ValueAnimator.INFINITE
                    addUpdateListener { a -> small.scaleX = a.animatedValue as Float; small.scaleY = a.animatedValue as Float }
                    start()
                }
            }
        } else {
            callPulse?.cancel(); callPulse = null; small.scaleX = 1f; small.scaleY = 1f
        }
        dot.text = when {
            lowBattery -> "${power.substringBefore(" ").toIntOrNull() ?: 0}%"
            isCall -> "☎"
            isMessage -> "✉"
            isPlaying -> listOf("▁", "▃", "▅", "▇", "▅", "▃")[waveFrame++ % 6]
            n != null && notificationStack.size > 1 -> notificationStack.size.toString()
            n != null || state?.state == PlaybackState.STATE_PLAYING -> "●"
            else -> ""
        }
        val length = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0
        val moved = if (state?.state == PlaybackState.STATE_PLAYING) ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong() else 0
        val notificationExtras = n?.notification?.extras
        val notificationProgressMax = notificationExtras?.getInt("android.progressMax", 0) ?: 0
        val hasNotificationProgress = notificationExtras?.containsKey("android.progress") == true && notificationProgressMax > 0
        bar.progress = when {
            hasNotificationProgress -> ((notificationExtras?.getInt("android.progress", 0) ?: 0) * 1000 / notificationProgressMax).coerceIn(0, 1000)
            length > 0 -> ((((state?.position ?: 0) + moved) * 1000 / length).toInt()).coerceIn(0, 1000)
            else -> 0
        }
        bar.visibility = if (hasNotificationProgress || (isPlaying && length > 0)) View.VISIBLE else View.INVISIBLE
        bar.isEnabled = !hasNotificationProgress && length > 0
        if (n == null && length <= 0 && power.substringAfter(" ", "0").toIntOrNull()?.let { it != 0 } == true) { dot.text = "⚡" }
        // Keep media controls available alongside a notification activity.
        music.visibility = if (isPlaying) View.VISIBLE else View.GONE
        alert.visibility = if ((n != null && rule(n.packageName) == "full") || (waterDue && n == null)) View.VISIBLE else View.GONE

        // Keep the Island completely off-screen when there is no actionable notification
        // and no actively playing media. Charging/Bluetooth status alone never opens it.
        val hasActivity = n != null || isPlaying || timerRunning || waterDue || lowBattery
        val canShow = hasActivity && !isLandscape() && focusOverlay == null &&
            !getSharedPreferences("lifeos_features", MODE_PRIVATE).getBoolean("gaming_mode", false)
        if (!hasActivity) {
            appearAnimator?.cancel()
            open = false
            full.visibility = View.GONE
            small.visibility = View.VISIBLE
            dot.visibility = View.VISIBLE
            dot.alpha = 1f
            small.alpha = 1f
            root?.alpha = 1f
            root?.scaleX = 1f
            root?.scaleY = 1f
            lp.width = px(126)
            lp.height = px(37)
            islandBackground?.cornerRadius = px(18).toFloat()
            val iconParams = small.layoutParams as? FrameLayout.LayoutParams
            iconParams?.marginStart = px(7)
            if (iconParams != null) small.layoutParams = iconParams
        }
        val wasHidden = root?.visibility != View.VISIBLE
        root?.visibility = if (canShow) View.VISIBLE else View.GONE
        if (canShow && wasHidden) animateIslandIn()
        if (lowBattery) islandBackground?.setColor(0xFFE8A0A5.toInt())
        else islandBackground?.setColor(0xFF111318.toInt())
        if (lowBattery) { title.setTextColor(0xFF351316.toInt()); sub.setTextColor(0xFF5B292E.toInt()) }
        else { title.setTextColor(Color.WHITE); sub.setTextColor(0xFF98989F.toInt()) }
        if (root?.isAttachedToWindow == true) runCatching { wm().updateViewLayout(root, lp) }
    }

    /**
     * Opens the selected notification using the app-provided activity PendingIntent.
     * Some notifications have no contentIntent or have one that was cancelled after
     * the notification was updated/removed, so handle both cases and provide a safe
     * fallback to the originating app instead of letting the Island click crash.
     */
    private fun openCurrentNotification() {
        if (waterDue && last == null) {
            waterDue = false
            val prefs = getSharedPreferences("lifeos_features", MODE_PRIVATE)
            val interval = prefs.getInt("water_interval_minutes", 60).coerceIn(15, 240)
            prefs.edit().putLong("water_next_at", System.currentTimeMillis() + interval * 60_000L).apply()
            scheduleWaterReminder()
            show()
            return
        }

        val item = last
        if (item == null) {
            android.widget.Toast.makeText(this, "No notification to open", android.widget.Toast.LENGTH_SHORT).show()
            toggle()
            return
        }

        val notification = item.notification
        val opened = runCatching {
            val pending = notification.contentIntent
            if (pending != null) {
                pending.send()
                true
            } else {
                false
            }
        }.getOrDefault(false)

        if (opened) {
            // Match Android's normal notification-tap behaviour for auto-cancel entries.
            if ((notification.flags and android.app.Notification.FLAG_AUTO_CANCEL) != 0) {
                runCatching { cancelNotification(item.key) }
                notificationStack.remove(item.key)
                if (last?.key == item.key) selectCurrentNotification()
            }
            toggle()
            show()
            return
        }

        // A few apps omit contentIntent. Launch their main screen as a useful fallback.
        val launchIntent = runCatching { packageManager.getLaunchIntentForPackage(item.packageName) }.getOrNull()
        if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val launched = runCatching {
                val fallback = android.app.PendingIntent.getActivity(
                    this,
                    item.packageName.hashCode(),
                    launchIntent,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                )
                fallback.send()
                true
            }.getOrDefault(false)
            if (launched) {
                toggle()
                return
            }
        }

        android.widget.Toast.makeText(
            this,
            "This notification cannot be opened by its app",
            android.widget.Toast.LENGTH_SHORT
        ).show()
        toggle()
    }

    private fun rememberNotification(n: StatusBarNotification) {
        if (n.packageName == packageName || n.isOngoing || n.notification.extras.containsKey("android.mediaSession")) return
        if (rule(n.packageName) == "blocked") return
        notificationStack[n.key] = n
        // Bound the in-memory stack; this is an active overlay queue, not a permanent history.
        while (notificationStack.size > 12) notificationStack.remove(notificationStack.keys.first())
    }

    private fun selectCurrentNotification() {
        last = notificationStack.values.sortedWith(compareBy<StatusBarNotification> { priority(it.packageName) }.thenByDescending { it.postTime }).firstOrNull()
    }

    private fun cycleNotification() {
        if (notificationStack.size < 2) return
        val ordered = notificationStack.values.sortedWith(compareBy<StatusBarNotification> { priority(it.packageName) }.thenByDescending { it.postTime })
        val currentIndex = ordered.indexOfFirst { it.key == last?.key }
        last = ordered[(currentIndex + 1).mod(ordered.size)]
        show()
    }

    override fun onNotificationPosted(n: StatusBarNotification) {
        if (n.packageName == packageName) return
        if (rule(n.packageName) == "blocked") {
            notificationStack.remove(n.key)
            if (last?.key == n.key) selectCurrentNotification()
        } else {
            rememberNotification(n)
            selectCurrentNotification()
        }
        show()
    }
    override fun onNotificationRemoved(n: StatusBarNotification) {
        notificationStack.remove(n.key)
        if (n.key == last?.key) selectCurrentNotification()
        show()
    }
    override fun onListenerDisconnected() {
        if (receiversRegistered) runCatching { unregisterReceiver(battery); unregisterReceiver(modeReceiver) }
        receiversRegistered = false
        if (sessionsListenerRegistered) runCatching { getSystemService(MediaSessionManager::class.java).removeOnActiveSessionsChangedListener(sessionsChanged) }
        sessionsListenerRegistered = false
        runCatching { observedController?.unregisterCallback(controllerCallback) }
        observedController = null
        handler.removeCallbacks(tick); handler.removeCallbacks(focusTick); handler.removeCallbacks(waterReminder); handler.removeCallbacks(islandRefresh)
        callPulse?.cancel(); callPulse = null
        focusOverlay?.let { runCatching { wm().removeView(it) } }; focusOverlay = null
        root?.let { runCatching { wm().removeView(it) } }; root = null; open = false
    }
}
