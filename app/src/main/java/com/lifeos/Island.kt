package com.lifeos

import android.animation.ValueAnimator
import android.content.ComponentName
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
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
    private lateinit var lp: WindowManager.LayoutParams
    private lateinit var small: ImageView
    private lateinit var dot: TextView
    private lateinit var full: LinearLayout
    private lateinit var art: ImageView
    private lateinit var title: TextView
    private lateinit var sub: TextView
    private lateinit var bar: ProgressBar
    private lateinit var music: LinearLayout
    private lateinit var alert: LinearLayout
    private val handler = Handler(Looper.getMainLooper())
    private val tick = object : Runnable { override fun run() { show(); if (open) handler.postDelayed(this, 1000) } }

    private fun px(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun wm() = getSystemService(WindowManager::class.java)
    private fun media() = getSystemService(MediaSessionManager::class.java).getActiveSessions(ComponentName(this, Island::class.java)).firstOrNull()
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
    private val battery = object : android.content.BroadcastReceiver() {
        override fun onReceive(c: android.content.Context, i: android.content.Intent) {
            val now = "${i.getIntExtra("level", 0)} ${i.getIntExtra("plugged", 0)}"
            if (now != power) { power = now; refreshWidgets(c) }
        }
    }

    override fun onListenerConnected() {
        registerReceiver(battery, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
        if (root != null || !Settings.canDrawOverlays(this)) return
        small = round(ImageView(this)); dot = line(14f, 0xFF32D74B.toInt()); art = round(ImageView(this))
        title = line(16f, Color.WHITE).apply { typeface = Typeface.DEFAULT_BOLD }; sub = line(14f, 0xFF98989F.toInt())
        bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000; progressTintList = android.content.res.ColorStateList.valueOf(Color.WHITE) }
        music = row().apply {
            button("⏮\uFE0E") { media()?.transportControls?.skipToPrevious() }
            button("⏯\uFE0E") { media()?.let { if (it.playbackState?.state == PlaybackState.STATE_PLAYING) it.transportControls.pause() else it.transportControls.play() } }
            button("⏭\uFE0E") { media()?.transportControls?.skipToNext() }
        }
        alert = row().apply {
            button("Open") { last?.notification?.contentIntent?.send(); toggle() }
            button("Dismiss") { last?.let { cancelNotification(it.key) }; last = null }
        }
        val words = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(px(14), 0, 0, 0); addView(title); addView(sub) }
        val head = row().apply { addView(art, px(58), px(58)); addView(words, LinearLayout.LayoutParams(0, -2, 1f)) }
        full = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(px(22), px(22), px(22), px(10))
            addView(head); addView(bar, -1, px(24)); addView(music); addView(alert)
        }
        root = FrameLayout(this).apply {
            background = GradientDrawable().apply { setColor(Color.BLACK); cornerRadius = px(44).toFloat() }
            clipToOutline = true
            addView(full)
            addView(small, FrameLayout.LayoutParams(px(24), px(24), Gravity.START or Gravity.CENTER_VERTICAL).apply { marginStart = px(7) })
            addView(dot, FrameLayout.LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL).apply { marginEnd = px(12) })
            setOnClickListener { toggle() }
        }
        lp = WindowManager.LayoutParams(px(126), px(37), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = px(4) }
        wm().addView(root, lp)
        show()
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
        if (root == null) return
        val n = last; val c = media(); val meta = c?.metadata; val state = c?.playbackState
        val icon = n?.let { runCatching { packageManager.getApplicationIcon(it.packageName) }.getOrNull() }
        val cover = meta?.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART) ?: meta?.getBitmap(MediaMetadata.METADATA_KEY_ART)
        if (n != null) {
            art.setImageDrawable(icon); small.setImageDrawable(icon)
            title.text = n.notification.extras.getCharSequence("android.title"); sub.text = n.notification.extras.getCharSequence("android.text")
        } else {
            art.setImageBitmap(cover); small.setImageBitmap(cover)
            title.text = meta?.getString(MediaMetadata.METADATA_KEY_TITLE) ?: "All quiet"
            sub.text = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        }
        dot.text = if (n != null || state?.state == PlaybackState.STATE_PLAYING) "●" else ""
        val length = meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0
        val moved = if (state?.state == PlaybackState.STATE_PLAYING) ((SystemClock.elapsedRealtime() - state.lastPositionUpdateTime) * state.playbackSpeed).toLong() else 0
        bar.progress = if (length > 0) (((state?.position ?: 0) + moved) * 1000 / length).toInt() else 0
        bar.visibility = if (n == null && length > 0) View.VISIBLE else View.INVISIBLE
        music.visibility = if (n == null) View.VISIBLE else View.GONE
        alert.visibility = if (n != null) View.VISIBLE else View.GONE
    }

    override fun onNotificationPosted(n: StatusBarNotification) {
        if (n.packageName == packageName) return
        if (!n.notification.extras.containsKey("android.mediaSession") && !n.isOngoing) last = n
        show()
    }
    override fun onNotificationRemoved(n: StatusBarNotification) { if (n.key == last?.key) last = null; show() }
    override fun onListenerDisconnected() { runCatching { unregisterReceiver(battery) }; handler.removeCallbacks(tick); root?.let { wm().removeView(it) }; root = null; open = false }
}
