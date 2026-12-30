package com.lifeos

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.*
import android.graphics.*
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

const val TAP = "com.lifeos.TAP"
private const val GREEN = 0xFF65C98B.toInt()
private const val RED = 0xFFE87983.toInt()
private const val BLUE = 0xFF8AA9E8.toInt()
private const val INK = 0xFFF2F2F3.toInt()
private const val MUTED = 0xFF92939B.toInt()
private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE

private fun RemoteViews.text(id: Int, value: CharSequence?, color: Int? = null) {
    setViewVisibility(id, if (value == null) View.GONE else View.VISIBLE)
    setTextViewText(id, value ?: "")
    if (color != null) setTextColor(id, color)
}
private fun RemoteViews.show(id: Int, on: Boolean) = setViewVisibility(id, if (on) View.VISIBLE else View.GONE)

abstract class Card(private val key: String, private val layout: Int, private val title: String, private val tab: String) : AppWidgetProvider() {
    abstract suspend fun draw(c: Context, v: RemoteViews)
    open suspend fun act(c: Context, what: String, arg: Long) {}

    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = background {
        var v = RemoteViews(c.packageName, layout)
        try {
            style(c, v)
            listOf(R.id.big, R.id.sub, R.id.trail, R.id.metrics, R.id.img, R.id.list, R.id.buttons).forEach { v.show(it, false) }
            v.text(R.id.h, "$title  ↗")
            // Only the title opens the app. Everything else acts in place.
            val open = Intent(c, MainActivity::class.java).setData(Uri.parse("life://$tab")).putExtra("tab", tab)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            v.setOnClickPendingIntent(R.id.h, PendingIntent.getActivity(c, tab.hashCode(), open, FLAGS))
            draw(c, v)
            // Inflate here first, so a broken layout reports its reason instead of "Couldn't load widget".
            v.apply(c, android.widget.FrameLayout(c))
        } catch (error: Throwable) {
            android.util.Log.e("LifeOSWidgets", "Unable to render $key", error)
            v = RemoteViews(c.packageName, android.R.layout.simple_list_item_1)
            v.setTextViewText(android.R.id.text1, "$key: ${error.cause ?: error}")
        }
        m.updateAppWidget(ids, v)
    }

    private fun style(c: Context, v: RemoteViews) {
        val p = c.getSharedPreferences("widget_custom", Context.MODE_PRIVATE)
        val global = c.getSharedPreferences("widget_appearance", Context.MODE_PRIVATE)
        val glass = p.getInt("${key}_glass", global.getInt("glass", 0))
        val step = listOf(0, 25, 50, 75, 100).minBy { kotlin.math.abs(it - glass) }
        val radius = listOf(12, 20, 28).minBy { kotlin.math.abs(it - p.getInt("${key}_radius", 28)) }
        val bg = c.resources.getIdentifier("widget_bg_g${step}_r$radius", "drawable", c.packageName)
        if (bg != 0) v.setInt(R.id.root, "setBackgroundResource", bg)
        val dp = when (p.getString("${key}_density", "balanced")) { "compact" -> 10; "detailed" -> 17; else -> 14 }
        val px = (dp * c.resources.displayMetrics.density).toInt()
        v.setViewPadding(R.id.root, px, px, px, px)
        v.show(R.id.root, p.getBoolean("${key}_visible", true))
    }

    private fun background(work: suspend () -> Unit) {
        val pending = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try { work() }
            catch (e: Exception) { android.util.Log.e("LifeOSWidgets", "Widget work failed", e) }
            finally { pending.finish() }
        }
    }

    protected fun tap(c: Context, what: String, arg: Long = 0): PendingIntent = PendingIntent.getBroadcast(c, 0,
        Intent(c, javaClass).setAction(TAP).setData(Uri.parse("tap://$key/$what/$arg"))
            .putExtra("what", what).putExtra("arg", arg), FLAGS)

    protected fun popup(c: Context, kind: String): PendingIntent = PendingIntent.getActivity(c, 0,
        Intent(c, QuickActivity::class.java).setData(Uri.parse("quick://$kind")).putExtra("kind", kind)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK), FLAGS)

    protected fun buttons(v: RemoteViews, a: String, onA: PendingIntent, b: String? = null, onB: PendingIntent? = null) {
        v.show(R.id.buttons, true)
        v.text(R.id.b1, a); v.setOnClickPendingIntent(R.id.b1, onA)
        v.text(R.id.b2, b); if (onB != null) v.setOnClickPendingIntent(R.id.b2, onB)
    }

    protected fun metrics(v: RemoteViews, vararg m: Triple<String, String, Int>) {
        v.show(R.id.metrics, true)
        listOf(R.id.v1 to R.id.l1, R.id.v2 to R.id.l2, R.id.v3 to R.id.l3).zip(m).forEach { (id, x) ->
            v.text(id.first, x.first, x.third); v.text(id.second, x.second)
        }
    }

    protected val rowIds = listOf(R.id.r1, R.id.r2, R.id.r3, R.id.r4)

    override fun onReceive(c: Context, i: Intent) {
        if (i.action == Intent.ACTION_POWER_CONNECTED || i.action == Intent.ACTION_POWER_DISCONNECTED) return refreshWidgets(c)
        if (i.action != TAP) return super.onReceive(c, i)
        background {
            act(c, i.getStringExtra("what").orEmpty(), i.getLongExtra("arg", 0))
            refreshWidgets(c)
        }
    }
}

class MoneyWidget : Card("money", R.layout.w_money, "Finance", "Money") {
    override suspend fun draw(c: Context, v: RemoteViews) {
        val d = Db.dao(c); val all = d.txns().first()
        val month = java.time.YearMonth.now()
        val tx = all.filter { it.category != "Transfer" && java.time.YearMonth.from(java.time.LocalDate.ofEpochDay(it.day)) == month }
        val income = tx.filter { it.paise > 0 }.sumOf { it.paise }
        val spent = -tx.filter { it.paise < 0 }.sumOf { it.paise }
        v.text(R.id.trail, "THIS MONTH")
        v.text(R.id.big, rupees(d.accounts().first().sumOf { it.opening } + all.sumOf { it.paise }))
        metrics(v, Triple(rupees(income), "INCOME", GREEN), Triple(rupees(spent), "EXPENSES", RED), Triple(rupees(income - spent), "NET", BLUE))
        buttons(v, "−  Expense", popup(c, "Expense"), "+  Income", popup(c, "Income"))
    }
}

class WaterWidget : Card("water", R.layout.w_water, "Water", "Today") {
    private suspend fun glasses(c: Context) = Db.dao(c).logs().first().filter { it.day == today() && it.itemId in -12L..-1L }
    override suspend fun draw(c: Context, v: RemoteViews) {
        val n = glasses(c).size
        v.text(R.id.big, "$n / 12")
        v.text(R.id.sub, if (n >= 12) "Goal reached today" else "${12 - n} glasses to go")
        v.show(R.id.img, true)
        v.setImageViewBitmap(R.id.img, picture(360, 40) { p ->
            for (k in 0..11) { p.color = if (k < n) BLUE else c.getColor(R.color.track); drawRoundRect(k * 30f + 2, 4f, k * 30f + 26, 36f, 9f, 9f, p) }
        })
        buttons(v, "+  Glass", tap(c, "add"), "Undo", tap(c, "undo"))
    }
    override suspend fun act(c: Context, what: String, arg: Long) {
        val have = glasses(c).map { it.itemId }
        if (what == "add") (1L..12L).firstOrNull { -it !in have }?.let { Db.dao(c).add(Log(-it, today())) }
        else have.minOrNull()?.let { Db.dao(c).delete(Log(it, today())) }
    }
}

private suspend fun toggle(c: Context, id: Long) {
    val old = Db.dao(c).logs().first().find { it.itemId == id && it.day == today() }
    if (old == null) Db.dao(c).add(Log(id, today())) else Db.dao(c).delete(old)
}

abstract class ListCard(key: String, layout: Int, title: String, private val kinds: List<String>) : Card(key, layout, title, "Life") {
    private val store = "widget_page_$key"
    override suspend fun draw(c: Context, v: RemoteViews) {
        val d = Db.dao(c); val logs = d.logs().first()
        val list = d.items().first().filter { i -> i.kind in kinds && (i.kind != "Task" || logs.none { it.itemId == i.id && it.day < today() }) }
        val done = logs.filter { it.day == today() }.map { it.itemId }.toSet()
        val pages = maxOf(1, (list.size + 3) / 4)
        val page = c.getSharedPreferences(store, Context.MODE_PRIVATE).getInt("page", 0) % pages
        val checkable = list.filter { it.kind != "Note" }
        v.text(R.id.trail, "${checkable.count { it.id in done }}/${checkable.size}" + if (pages > 1) "  ›" else "")
        v.setOnClickPendingIntent(R.id.trail, tap(c, "page"))
        v.show(R.id.list, true)
        if (list.isEmpty()) v.text(R.id.sub, "Nothing yet. Add one below.")
        rowIds.forEachIndexed { n, row ->
            val i = list.getOrNull(page * 4 + n)
            val checked = i != null && i.id in done
            val label: CharSequence? = i?.let {
                android.text.SpannableString((if (it.kind == "Note") "•   " else if (checked) "●   " else "○   ") + it.title).apply {
                    setSpan(android.text.style.ForegroundColorSpan(if (it.kind == "Note") BLUE else if (checked) GREEN else MUTED), 0, 1, 0)
                    if (checked) setSpan(android.text.style.StrikethroughSpan(), 4, length, 0)
                }
            }
            v.text(row, label, if (checked) MUTED else INK)
            // Notes aren't checkable; 0 makes the tap a no-op and clears an older handler.
            if (i != null) v.setOnClickPendingIntent(row, tap(c, "toggle", if (i.kind == "Note") 0 else i.id))
        }
        if (kinds.size > 1) buttons(v, "+  Task", popup(c, "Task"), "+  Note", popup(c, "Note"))
        else buttons(v, "+  Habit", popup(c, "Habit"))
    }
    override suspend fun act(c: Context, what: String, arg: Long) {
        if (what == "toggle" && arg > 0) toggle(c, arg)
        if (what == "page") c.getSharedPreferences(store, Context.MODE_PRIVATE).let { it.edit().putInt("page", it.getInt("page", 0) + 1).apply() }
    }
}
class LifeWidget : ListCard("habits", R.layout.w_habits, "Habits", listOf("Habit"))
class NoteWidget : ListCard("tasks", R.layout.w_tasks, "Tasks", listOf("Task", "Note"))

class StreakWidget : Card("contributions", R.layout.w_contributions, "Contributions", "Life") {
    private suspend fun next(c: Context): Item? {
        val done = Db.dao(c).logs().first().filter { it.day == today() }.map { it.itemId }
        return Db.dao(c).items().first().firstOrNull { it.kind == "Habit" && it.id !in done }
    }
    override suspend fun draw(c: Context, v: RemoteViews) {
        val counts = Db.dao(c).logs().first().filter { it.itemId > 0 }.groupingBy { it.day }.eachCount()
        var day = if (today() in counts) today() else today() - 1
        var streak = 0
        while (day in counts) { streak++; day-- }
        v.text(R.id.trail, "● $streak day streak", GREEN)
        v.show(R.id.img, true)
        val start = today() - 175 - java.time.LocalDate.now().dayOfWeek.value % 7
        v.setImageViewBitmap(R.id.img, picture(520, 140) { p ->
            for (n in 0..(today() - start).toInt()) {
                val k = counts[start + n] ?: 0
                p.color = when { k == 0 -> 0xFF25272D.toInt(); k == 1 -> 0xFF285B43.toInt(); k <= 3 -> 0xFF39865C.toInt(); else -> GREEN }
                val x = (n / 7) * 20f; val y = (n % 7) * 20f
                drawRoundRect(x, y, x + 17, y + 17, 5f, 5f, p)
            }
        })
        val habit = next(c)
        if (habit != null) buttons(v, "✓  ${habit.title}", tap(c, "done", habit.id))
        else v.text(R.id.sub, "No habits left to check off today")
    }
    override suspend fun act(c: Context, what: String, arg: Long) { Db.dao(c).add(Log(arg, today())) }
}

class SystemWidget : Card("system", R.layout.w_system, "System", "System") {
    override suspend fun draw(c: Context, v: RemoteViews) {
        val stats = deviceStats(c)
        fun meter(name: Int, value: Int, bar: Int, label: String, regex: String) {
            val g = Regex(regex).find(stats)?.groupValues
            val used = g?.get(1)?.toFloatOrNull() ?: 0f
            val total = g?.get(2)?.toFloatOrNull() ?: 0f
            v.setTextViewText(name, label)
            v.setTextViewText(value, if (total > 0) "${(used * 100 / total).toInt()}%" else "—")
            v.setProgressBar(bar, 100, if (total > 0) (used * 100 / total).toInt() else 0, false)
        }
        meter(R.id.ram_name, R.id.ram_val, R.id.ram_bar, "RAM", """RAM ([\d.]+) / ([\d.]+)""")
        meter(R.id.disk_name, R.id.disk_val, R.id.disk_bar, "Storage", """Disk ([\d.]+) / ([\d.]+)""")

        val level = (Regex("""(\d+)%""").find(stats)?.groupValues?.get(1)?.toInt() ?: 0).coerceIn(0, 100)
        val charging = stats.startsWith("⚡") && level < 100
        v.setTextViewText(R.id.batt_name, if (charging) "Charging" else "Battery")
        v.setTextViewText(R.id.batt_val, "$level%")
        v.setProgressBar(R.id.batt_bar, 100, level, false)
        v.show(R.id.batt, !charging)
        v.show(R.id.charging, charging)
        v.setImageViewBitmap(R.id.batt, battery(level / 100f, if (level <= 20) RED else GREEN))
        // Four frames that fill from the current level to full, looped by the ViewFlipper.
        if (charging) listOf(R.id.f0, R.id.f1, R.id.f2, R.id.f3).forEachIndexed { n, id ->
            v.setImageViewBitmap(id, battery(level / 100f + (1f - level / 100f) * n / 3f, GREEN))
        }

        val rx = android.net.TrafficStats.getTotalRxBytes(); val tx = android.net.TrafficStats.getTotalTxBytes()
        delay(1000)
        v.setTextViewText(R.id.down_label, "↓ DOWN")
        v.setTextViewText(R.id.up_label, "↑ UP")
        v.setTextViewText(R.id.down, rate(android.net.TrafficStats.getTotalRxBytes() - rx))
        v.setTextViewText(R.id.up, rate(android.net.TrafficStats.getTotalTxBytes() - tx))
        v.text(R.id.trail, "↻")
        v.setOnClickPendingIntent(R.id.trail, tap(c, "refresh"))
    }
    private fun battery(fill: Float, color: Int) = picture(60, 60) { p ->
        p.color = INK; p.style = Paint.Style.STROKE; p.strokeWidth = 5f
        drawRoundRect(14f, 10f, 46f, 56f, 7f, 7f, p)
        p.style = Paint.Style.FILL
        drawRoundRect(23f, 2f, 37f, 9f, 2f, 2f, p)
        p.color = color
        drawRoundRect(20f, 50f - 34f * fill.coerceIn(0f, 1f), 40f, 50f, 2f, 2f, p)
    }
    private fun rate(b: Long) = when {
        b >= 1_000_000 -> "%.1f MB/s".format(b / 1_000_000.0)
        b >= 1_000 -> "${b / 1_000} KB/s"
        else -> "${b.coerceAtLeast(0)} B/s"
    }
}

private fun clips(c: Context) = runCatching {
    org.json.JSONArray(c.getSharedPreferences("lifeos_features", Context.MODE_PRIVATE).getString("clipboard_vault", "[]"))
}.getOrElse { org.json.JSONArray() }

class ClipboardWidget : Card("clipboard", R.layout.w_clipboard, "Clipboard", "Tools") {
    override suspend fun draw(c: Context, v: RemoteViews) {
        val a = clips(c)
        v.text(R.id.trail, "TAP TO COPY")
        v.show(R.id.list, true)
        if (a.length() == 0) v.text(R.id.sub, "No saved clips yet")
        rowIds.forEachIndexed { n, row ->
            val index = a.length() - 1 - n
            v.text(row, if (index < 0) null else a.optJSONObject(index)?.optString("text")?.replace('\n', ' ')?.take(100))
            if (index >= 0) v.setOnClickPendingIntent(row, tap(c, "copy", index.toLong()))
        }
        buttons(v, "+  Save clipboard", popup(c, "Clip"))
    }
    override suspend fun act(c: Context, what: String, arg: Long) {
        val text = clips(c).optJSONObject(arg.toInt())?.optString("text") ?: return
        withContext(Dispatchers.Main) {
            c.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Life OS", text))
            Toast.makeText(c, "Copied", Toast.LENGTH_SHORT).show()
        }
    }
}

private fun picture(w: Int, h: Int, draw: Canvas.(Paint) -> Unit): Bitmap =
    Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { Canvas(it).draw(Paint(Paint.ANTI_ALIAS_FLAG)) }

class ClockWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) =
        m.updateAppWidget(ids, RemoteViews(c.packageName, R.layout.clock_widget))
}

fun refreshWidgets(c: Context) = listOf(MoneyWidget::class.java, LifeWidget::class.java, SystemWidget::class.java,
    WaterWidget::class.java, StreakWidget::class.java, NoteWidget::class.java, ClipboardWidget::class.java).forEach {
    val ids = AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, it))
    if (ids.isNotEmpty()) c.sendBroadcast(Intent(c, it).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
}
