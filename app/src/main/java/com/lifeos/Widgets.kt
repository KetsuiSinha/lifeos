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

    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) = background {
        val v = RemoteViews(c.packageName, layout)
        val open = Intent(c, MainActivity::class.java).setData(Uri.parse("life://$tab")).putExtra("tab", tab)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        v.setOnClickPendingIntent(R.id.root, PendingIntent.getActivity(c, 0, open, PendingIntent.FLAG_IMMUTABLE))
        face = c.resources.getFont(R.font.urbanist_semi)
        draw(c, v)
        m.updateAppWidget(ids, v)
    }
    private fun background(work: suspend () -> Unit) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch { work(); pending.finish() }
    }
    protected fun tap(c: Context, id: Long): PendingIntent = PendingIntent.getBroadcast(c, 0,
        Intent(c, javaClass).setAction(TAP).setData(Uri.parse("tap://$id")).putExtra("id", id), PendingIntent.FLAG_IMMUTABLE)
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != TAP) return super.onReceive(c, i)
        background {
            val dao = Db.dao(c); val logs = dao.logs().first(); val id = i.getLongExtra("id", 0)
            if (id == 0L) {
                val have = logs.filter { it.day == today() }.map { it.itemId }
                (1L..8L).firstOrNull { -it !in have }?.let { dao.add(Log(-it, today())) }
            } else {
                val habit = dao.items().first().any { it.id == id && it.kind == "Habit" }
                val old = logs.find { it.itemId == id && (!habit || it.day == today()) }
                if (old == null) dao.add(Log(id, today())) else dao.delete(old)
            }
            refreshWidgets(c)
        }
    }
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
        val n = Db.dao(c).logs().first().count { it.day == today() && it.itemId in -8L..-1L }
        v.setTextViewText(R.id.h, "Water")
        v.setImageViewBitmap(R.id.img, picture(200, 200) { p ->
            p.style = Paint.Style.STROKE; p.strokeWidth = 22f; p.strokeCap = Paint.Cap.ROUND
            p.color = c.getColor(R.color.track); drawCircle(100f, 100f, 84f, p)
            p.shader = LinearGradient(0f, 0f, 200f, 200f, 0xFF64D2FF.toInt(), 0xFF5E5CE6.toInt(), Shader.TileMode.CLAMP)
            if (n > 0) drawArc(16f, 16f, 184f, 184f, -90f, n * 45f, false, p)
            p.shader = null; p.style = Paint.Style.FILL; p.textSize = 42f; p.textAlign = Paint.Align.CENTER
            p.color = c.getColor(R.color.ink); drawText("${n * 100 / 8}%", 100f, 114f, p)
        })
        v.setTextViewText(R.id.t, "$n of 8, tap to add")
        v.setOnClickPendingIntent(R.id.root, tap(c, 0))
    }
}
class StreakWidget : Card(R.layout.image_widget, "Life") {
    override suspend fun draw(c: Context, v: RemoteViews) {
        val counts = Db.dao(c).logs().first().filter { it.itemId > 0 }.groupingBy { it.day }.eachCount()
        hide(v, R.id.h, R.id.t)
        v.setImageViewBitmap(R.id.img, picture(320, 140) { p ->
            for (n in 0..111) {
                val k = counts[today() - 111 + n] ?: 0
                p.color = if (k == 0) c.getColor(R.color.track) else Color.argb(minOf(255, 90 + k * 55), 63, 191, 111)
                val x = (n / 7) * 20f; val y = (n % 7) * 20f
                drawRoundRect(x, y, x + 16, y + 16, 5f, 5f, p)
            }
        })
    }
}
abstract class ListCard(private val kind: String, private val heading: String) : Card(R.layout.list_widget, "Life") {
    override suspend fun draw(c: Context, v: RemoteViews) {
        val d = Db.dao(c); val logs = d.logs().first(); val items = d.items().first()
        val list = items.filter { i -> i.kind == kind && (kind != "Task" || logs.none { it.itemId == i.id && it.day < today() }) }
        val note = if (kind == "Task") items.find { it.kind == "Note" } else null
        v.setTextViewText(R.id.h, heading)
        listOf(R.id.r1, R.id.r2, R.id.r3, R.id.r4).forEachIndexed { n, row ->
            val i = if (n == 3 && note != null) note else list.getOrNull(n)
            val done = logs.any { it.itemId == i?.id && it.day == today() }
            v.setTextViewText(row, when { i == null -> ""; i.kind == "Note" -> "✎  ${i.title}"; done -> "◉  ${i.title}"; else -> "○  ${i.title}" })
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
        hide(v, R.id.h, R.id.t)
        v.setImageViewBitmap(R.id.img, picture(320, 140) { p ->
            fun bar(y: Float, label: String, part: Float, color: Int) {
                p.color = c.getColor(R.color.ink); p.textSize = 25f; drawText(label, 4f, y, p)
                p.color = c.getColor(R.color.track); drawRoundRect(4f, y + 12, 316f, y + 26, 7f, 7f, p)
                p.color = color; drawRoundRect(4f, y + 12, 4 + 312 * part, y + 26, 7f, 7f, p)
            }
            bar(30f, lines[0], battery / 100f, GREEN)
            bar(100f, lines[1], 1f - m.availMem.toFloat() / m.totalMem, 0xFF8B7CF6.toInt())
        })
    }
}
class ClockWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) =
        m.updateAppWidget(ids, RemoteViews(c.packageName, R.layout.clock_widget))
}

fun refreshWidgets(c: Context) = listOf(MoneyWidget::class.java, LifeWidget::class.java, SystemWidget::class.java,
    WaterWidget::class.java, StreakWidget::class.java, NoteWidget::class.java).forEach {
    val ids = AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, it))
    c.sendBroadcast(Intent(c, it).setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids))
}
