package com.lifeos

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.graphics.*
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

const val TAP = "com.lifeos.TAP"
const val GREEN = 0xFF3FBF6F.toInt()
const val RED = 0xFFEF5F5A.toInt()

abstract class Card(private val layout: Int, private val tab: String = "Today") : AppWidgetProvider() {
    abstract suspend fun draw(c: Context, v: RemoteViews)

    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) {
        if (ids.isEmpty()) return
        background {
            val views = RemoteViews(c.packageName, layout)
            try {
                val open = Intent(c, MainActivity::class.java)
                    .setData(Uri.parse("life://$tab"))
                    .putExtra("tab", tab)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                views.setOnClickPendingIntent(
                    R.id.root,
                    PendingIntent.getActivity(c, tab.hashCode(), open, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                )
                face = c.resources.getFont(R.font.urbanist_semi)
                applyWidgetAppearance(c, views, javaClass.simpleName, layout)
                draw(c, views)
                m.updateAppWidget(ids, views)
            } catch (error: Exception) {
                android.util.Log.e("LifeOSWidgets", "Unable to render ${javaClass.simpleName}", error)
                val fallback = RemoteViews(c.packageName, R.layout.text_widget)
                fallback.setTextViewText(R.id.h, "${tab} widget")
                fallback.setTextViewText(R.id.t, "Open Life OS to refresh this widget")
                runCatching { m.updateAppWidget(ids, fallback) }
            }
        }
    }
    private fun background(work: suspend () -> Unit) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try { work() }
            catch (error: Exception) { android.util.Log.e("LifeOSWidgets", "Widget update failed", error) }
            finally { pending.finish() }
        }
    }
    protected fun tap(c: Context, id: Long): PendingIntent = PendingIntent.getBroadcast(c, 0,
        Intent(c, javaClass).setAction(TAP).setData(Uri.parse("tap://$id")).putExtra("id", id), PendingIntent.FLAG_IMMUTABLE)
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != TAP) return super.onReceive(c, i)
        background {
            val dao = Db.dao(c); val logs = dao.logs().first(); val id = i.getLongExtra("id", 0)
            if (id == 0L) {
                val have = logs.filter { it.day == today() }.map { it.itemId }
                (1L..12L).firstOrNull { -it !in have }?.let { dao.add(Log(-it, today())) }
                val count = dao.logs().first().count { it.day == today() && it.itemId in -12L..-1L }
                val prefs = c.getSharedPreferences("widget_water", Context.MODE_PRIVATE)
                for (frame in 1..8) {
                    prefs.edit().putFloat("progress", (count - 1).coerceAtLeast(0) + frame / 8f).apply()
                    val ids = AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, WaterWidget::class.java))
                    c.sendBroadcast(Intent(c, WaterWidget::class.java).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
                    delay(65)
                }
                prefs.edit().remove("progress").apply()
            } else {
                val habit = dao.items().first().any { it.id == id && it.kind == "Habit" }
                val old = logs.find { it.itemId == id && (!habit || it.day == today()) }
                if (old == null) dao.add(Log(id, today())) else dao.delete(old)
            }
            refreshWidgets(c)
        }
    }
}


private fun applyWidgetAppearance(c: Context, v: RemoteViews, className: String, layout: Int) {
    val key = when (className) {
        "MoneyWidget" -> "money"
        "LifeWidget" -> "habits"
        "SystemWidget" -> "system"
        "WaterWidget" -> "water"
        "StreakWidget" -> "contributions"
        "NoteWidget" -> "tasks"
        "ClipboardWidget" -> "clipboard"
        else -> "default"
    }
    val prefs = c.getSharedPreferences("widget_custom", Context.MODE_PRIVATE)
    val global = c.getSharedPreferences("widget_appearance", Context.MODE_PRIVATE)
    val glass = prefs.getInt("${key}_glass", global.getInt("glass", 78)).coerceIn(0, 100)
    val glassStep = listOf(0, 25, 50, 75, 100).minBy { kotlin.math.abs(it - glass) }
    val radius = prefs.getInt("${key}_radius", 20).let { listOf(12, 20, 28).minBy { r -> kotlin.math.abs(r - it) } }
    val bgId = c.resources.getIdentifier("widget_bg_g${glassStep}_r${radius}", "drawable", c.packageName)
    if (bgId != 0) v.setInt(R.id.root, "setBackgroundResource", bgId)
    val accent = when (prefs.getString("${key}_accent", "green")) {
        "blue" -> 0xFF8AA9E8.toInt()
        "amber" -> 0xFFE6B86A.toInt()
        "white" -> 0xFFE8E9EC.toInt()
        else -> 0xFF65C98B.toInt()
    }
    // RemoteViews throws when an action targets an ID absent from the selected layout.
    v.setTextColor(R.id.h, accent)
    if (layout == R.layout.image_widget || layout == R.layout.text_widget) {
        v.setTextColor(R.id.t, accent)
    } else {
        listOf(R.id.r1, R.id.r2, R.id.r3, R.id.r4).forEach { v.setTextColor(it, accent) }
    }
    val density = prefs.getString("${key}_density", "balanced") ?: "balanced"
    val compact = density == "compact"
    val detailed = density == "detailed"
    v.setViewPadding(R.id.root, if (compact) 7 else if (detailed) 15 else 11,
        if (compact) 7 else if (detailed) 15 else 11, if (compact) 7 else if (detailed) 15 else 11,
        if (compact) 7 else if (detailed) 15 else 11)
    v.setTextViewTextSize(R.id.h, android.util.TypedValue.COMPLEX_UNIT_SP, if (compact) 13f else if (detailed) 17f else 15f)
    if (layout == R.layout.image_widget || layout == R.layout.text_widget) {
        v.setTextViewTextSize(R.id.t, android.util.TypedValue.COMPLEX_UNIT_SP, if (compact) 10f else if (detailed) 13f else 12f)
    }
    if (density == "compact" && (layout == R.layout.image_widget || layout == R.layout.text_widget)) {
        v.setViewPadding(R.id.t, 0, 0, 0, 0)
    }
    val visible = prefs.getBoolean("${key}_visible", true)
    v.setViewVisibility(R.id.root, if (visible) View.VISIBLE else View.GONE)
}

private var face: Typeface? = null
fun picture(w: Int, h: Int, draw: Canvas.(Paint) -> Unit): Bitmap =
    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).draw(Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = face }) }
private fun hide(v: RemoteViews, vararg ids: Int) = ids.forEach { v.setViewVisibility(it, View.GONE) }

class MoneyWidget : Card(R.layout.image_widget, "Money") {
    override suspend fun draw(c: Context, v: RemoteViews) {
        val d = Db.dao(c); val all = d.txns().first()
        val total = d.accounts().first().sumOf { it.opening } + all.sumOf { it.paise }
        val week = (6 downTo 0).map { n -> all.filter { it.day == today() - n && it.category != "Transfer" } }
        val earned = week.map { day -> day.filter { it.paise > 0 }.sumOf { it.paise } }
        val spent = week.map { day -> -day.filter { it.paise < 0 }.sumOf { it.paise } }
        val max = maxOf(1L, (earned + spent).max()).toFloat()
        v.setTextViewText(R.id.h, rupees(total))
        v.setImageViewBitmap(R.id.img, picture(280, 130) { p ->
            for (n in 0..6) {
                p.color = GREEN; drawRoundRect(n * 40f + 4, 122 - 118 * earned[n] / max, n * 40f + 18, 130f, 7f, 7f, p)
                p.color = RED; drawRoundRect(n * 40f + 20, 122 - 118 * spent[n] / max, n * 40f + 34, 130f, 7f, 7f, p)
            }
        })
        val s = android.text.SpannableString("▲ ${rupees(earned.sum())}\n▼ ${rupees(spent.sum())}  7 days")
        val cut = s.indexOf('\n')
        s.setSpan(android.text.style.ForegroundColorSpan(GREEN), 0, cut, 0)
        s.setSpan(android.text.style.ForegroundColorSpan(RED), cut + 1, s.length, 0)
        v.setTextViewText(R.id.t, s)
    }
}
class WaterWidget : Card(R.layout.image_widget) {
    override suspend fun draw(c: Context, v: RemoteViews) {
        val n = Db.dao(c).logs().first().count { it.day == today() && it.itemId in -12L..-1L }
        val animated = c.getSharedPreferences("widget_water", Context.MODE_PRIVATE).getFloat("progress", n.toFloat()).coerceIn(0f, 12f)
        v.setTextViewText(R.id.h, "Water")
        v.setImageViewBitmap(R.id.img, picture(200, 200) { p ->
            p.style = Paint.Style.STROKE; p.strokeWidth = 22f; p.strokeCap = Paint.Cap.ROUND
            p.color = c.getColor(R.color.track); drawCircle(100f, 100f, 84f, p)
            p.shader = LinearGradient(0f, 0f, 200f, 200f, 0xFF64D2FF.toInt(), 0xFF5E5CE6.toInt(), Shader.TileMode.CLAMP)
            if (animated > 0f) drawArc(16f, 16f, 184f, 184f, -90f, animated * 30f, false, p)
            p.shader = null; p.style = Paint.Style.FILL; p.textSize = 42f; p.textAlign = Paint.Align.CENTER
            p.color = c.getColor(R.color.ink); drawText("${(animated * 100 / 12).toInt()}%", 100f, 114f, p)
        })
        v.setTextViewText(R.id.t, "$n of 12, tap to add")
        v.setOnClickPendingIntent(R.id.root, tap(c, 0))
    }
}
class StreakWidget : Card(R.layout.image_widget, "Life") {
    override suspend fun draw(c: Context, v: RemoteViews) {
        val counts = Db.dao(c).logs().first().filter { it.itemId > 0 }.groupingBy { it.day }.eachCount()
        val month = java.time.YearMonth.now()
        val start = month.atDay(1).minusDays(10)
        val days = month.lengthOfMonth() + 20
        val leading = start.dayOfWeek.value % 7
        v.setTextViewText(R.id.h, "${month.month.name.lowercase().replaceFirstChar { it.uppercase() }} contributions")
        v.setTextViewText(R.id.t, "10 days before  ·  ${month.year}  ·  10 days after")
        v.setImageViewBitmap(R.id.img, picture(320, 330) { p ->
            val labels = listOf("S", "M", "T", "W", "T", "F", "S")
            p.color = 0xFF92939B.toInt(); p.textSize = 11f; p.textAlign = Paint.Align.CENTER
            labels.forEachIndexed { i, label -> drawText(label, (i + .5f) * 45f, 13f, p) }
            val cell = 25f; val gap = 8f; val top = 24f
            for (index in 0 until days) {
                val date = start.plusDays(index.toLong())
                val position = leading + index
                val col = position % 7; val row = position / 7
                val count = counts[date.toEpochDay()] ?: 0
                p.color = when {
                    count == 0 -> if (java.time.YearMonth.from(date) == month) 0xFF292C32.toInt() else 0xFF1C1E23.toInt()
                    count == 1 -> 0xFF285B43.toInt()
                    count <= 3 -> 0xFF39865C.toInt()
                    else -> GREEN
                }
                val x = col * (cell + gap) + 3f; val y = top + row * (cell + gap)
                drawRoundRect(x, y, x + cell, y + cell, 7f, 7f, p)
                p.color = if (java.time.YearMonth.from(date) == month) 0xFFE8E9EC.toInt() else 0xFF777982.toInt()
                p.textSize = 12f; p.textAlign = Paint.Align.CENTER
                drawText(date.dayOfMonth.toString(), x + cell / 2f, y + 22f, p)
            }
        })
    }
}

abstract class ListCard(private val kind: String, private val heading: String) : Card(R.layout.list_widget, "Life") {
    override suspend fun draw(c: Context, v: RemoteViews) {
        val d = Db.dao(c); val logs = d.logs().first(); val items = d.items().first()
        val list = items.filter { i -> i.kind == kind }
        val note = if (kind == "Task") items.find { it.kind == "Note" } else null
        v.setTextViewText(R.id.h, heading)
        listOf(R.id.r1, R.id.r2, R.id.r3, R.id.r4).forEachIndexed { n, row ->
            val i = if (n == 3 && note != null) note else list.getOrNull(n)
            val done = logs.any { it.itemId == i?.id && it.day == today() }
            v.setTextViewText(row, when { i == null -> ""; i.kind == "Note" -> "✎  ${i.title}"; done -> "◉  ${i.title}"; else -> "○  ${i.title}" })
            val density = c.getSharedPreferences("widget_custom", Context.MODE_PRIVATE).getString("${if (kind == "Habit") "habits" else "tasks"}_density", "balanced")
            v.setTextViewTextSize(row, android.util.TypedValue.COMPLEX_UNIT_SP, if (density == "compact") 11f else if (density == "detailed") 15f else 13f)
            if (i != null && i.kind != "Note") v.setOnClickPendingIntent(row, tap(c, i.id))
        }
    }
}
class LifeWidget : ListCard("Habit", "Habits")
class NoteWidget : ListCard("Task", "Tasks and notes")
class SystemWidget : Card(R.layout.image_widget, "System") {
    override suspend fun draw(c: Context, v: RemoteViews) {
        val lines = deviceStats(c).lines()
        val battery = Regex("""(\d+)%""").find(lines[0])?.groupValues?.get(1)?.toInt() ?: 0
        val m = android.app.ActivityManager.MemoryInfo().also { c.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(it) }
        val rxBefore = android.net.TrafficStats.getTotalRxBytes()
        val txBefore = android.net.TrafficStats.getTotalTxBytes()
        delay(1000)
        val rxAfter = android.net.TrafficStats.getTotalRxBytes()
        val txAfter = android.net.TrafficStats.getTotalTxBytes()
        val down = if (rxBefore >= 0 && rxAfter >= rxBefore) rxAfter - rxBefore else 0L
        val up = if (txBefore >= 0 && txAfter >= txBefore) txAfter - txBefore else 0L
        v.setTextViewText(R.id.h, "Device monitor")
        v.setTextViewText(R.id.t, "↓ ${trafficRate(down)}     ↑ ${trafficRate(up)}")
        v.setImageViewBitmap(R.id.img, picture(320, 110) { p ->
            fun bar(y: Float, label: String, part: Float, color: Int) {
                p.color = c.getColor(R.color.ink); p.textSize = 22f; drawText(label, 4f, y, p)
                p.color = c.getColor(R.color.track); drawRoundRect(4f, y + 10, 316f, y + 23, 7f, 7f, p)
                p.color = color; drawRoundRect(4f, y + 10, 4 + 312 * part.coerceIn(0f, 1f), y + 23, 7f, 7f, p)
            }
            bar(25f, "Battery ${battery}%", battery / 100f, GREEN)
            bar(82f, "RAM", 1f - m.availMem.toFloat() / m.totalMem, 0xFF8B9FC8.toInt())
        })
    }
}
private fun trafficRate(bytesPerSecond: Long): String = when {
    bytesPerSecond >= 1_000_000 -> String.format(java.util.Locale.US, "%.1f MB/s", bytesPerSecond / 1_000_000.0)
    bytesPerSecond >= 1_000 -> String.format(java.util.Locale.US, "%.0f KB/s", bytesPerSecond / 1_000.0)
    else -> "$bytesPerSecond B/s"
}

class ClipboardWidget : Card(R.layout.text_widget, "Tools") {
    override suspend fun draw(c: Context, v: RemoteViews) {
        val raw = c.getSharedPreferences("lifeos_features", Context.MODE_PRIVATE).getString("clipboard_vault", "[]") ?: "[]"
        val clips = runCatching { org.json.JSONArray(raw) }.getOrElse { org.json.JSONArray() }
        v.setTextViewText(R.id.h, "Clipboard history  ·  ${clips.length()}")
        val latest = clips.optJSONObject(clips.length() - 1)?.optString("text").orEmpty()
        v.setTextViewText(R.id.t, if (latest.isBlank()) "No saved clips yet · capture from Tools" else latest.replace('\n', ' ').take(100))
    }
}

class ClockWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) =
        m.updateAppWidget(ids, RemoteViews(c.packageName, R.layout.clock_widget))
}

fun refreshWidgets(c: Context) = listOf(MoneyWidget::class.java, LifeWidget::class.java, SystemWidget::class.java,
    WaterWidget::class.java, StreakWidget::class.java, NoteWidget::class.java, ClipboardWidget::class.java).forEach {
    val ids = AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, it))
    c.sendBroadcast(Intent(c, it).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
}
