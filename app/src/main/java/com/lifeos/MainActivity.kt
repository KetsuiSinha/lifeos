package com.lifeos

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter

private val Ink = Color(0xFFF2F2F3)
private val Muted = Color(0xFF92939B)
private val Green = Color(0xFF65C98B)
private val Red = Color(0xFFE87983)
private val Blue = Color(0xFF8AA9E8)
private val CanvasBg = Color(0xFF090A0C)
private val CardBg = Color(0xFF111216)
private val CardEdge = Color(0xFF292B31)
val Accent = Color(0xFF65C98B)
val Urbanist = FontFamily(Font(R.font.urbanist, FontWeight.Normal), Font(R.font.urbanist_semi, FontWeight.SemiBold))

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        setContent {
            val prefs = getSharedPreferences("ui", MODE_PRIVATE)
            var mode by remember { mutableStateOf(prefs.getString("theme", "Dark") ?: "Dark") }
            val dark = mode != "Light"
            SideEffect {
                val t = android.graphics.Color.TRANSPARENT
                val bars = if (dark) SystemBarStyle.dark(t) else SystemBarStyle.light(t, t)
                enableEdgeToEdge(bars, bars)
            }
            val scheme = darkColorScheme(
                primary = Green, onPrimary = Color(0xFF07110B), secondary = Blue,
                background = CanvasBg, surface = CardBg, onSurface = Ink,
                onBackground = Ink, outlineVariant = CardEdge, surfaceVariant = Color(0xFF1A1C21)
            )
            MaterialTheme(colorScheme = scheme, typography = Typography().run {
                copy(
                    displayLarge = displayLarge.copy(fontFamily = Urbanist),
                    displayMedium = displayMedium.copy(fontFamily = Urbanist),
                    headlineMedium = headlineMedium.copy(fontFamily = Urbanist),
                    titleLarge = titleLarge.copy(fontFamily = Urbanist),
                    titleMedium = titleMedium.copy(fontFamily = Urbanist),
                    bodyLarge = bodyLarge.copy(fontFamily = Urbanist),
                    bodyMedium = bodyMedium.copy(fontFamily = Urbanist),
                    labelLarge = labelLarge.copy(fontFamily = Urbanist)
                )
            }) {
                Surface(Modifier.fillMaxSize(), color = CanvasBg) {
                    App(intent.getStringExtra("tab") ?: "Today", mode) {
                        mode = it; prefs.edit().putString("theme", it).apply()
                    }
                }
            }
        }
    }
    override fun onStop() { super.onStop(); refreshWidgets(this) }
}

@Composable private fun App(start: String, mode: String, setMode: (String) -> Unit) {
    var tab by remember { mutableStateOf(start) }
    Column(
        Modifier.fillMaxSize().background(CanvasBg)
            .statusBarsPadding().navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        AnimatedContent(
            tab, Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = { (fadeIn(tween(180)) + slideInVertically { it / 18 }) togetherWith
                (fadeOut(tween(120)) + slideOutVertically { -it / 24 }) },
            label = "pages"
        ) { page ->
            when (page) {
                "Today" -> TodayDashboard(onNavigate = { tab = it })
                "Money" -> Money()
                "Life" -> Life()
                "Tools" -> FeaturesHub()
                else -> SystemPage(mode, setMode)
            }
        }
        BottomDock(tab) { tab = it }
    }
}

@Composable private fun BottomDock(selected: String, onSelect: (String) -> Unit) {
    Surface(
        color = Color(0xFF050506), shape = CircleShape,
        border = BorderStroke(1.dp, Color(0xFF24252A)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(Modifier.padding(5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            listOf("Today" to "⌂", "Money" to "▤", "Life" to "◷", "Tools" to "✦", "System" to "⌘").forEach { (name, glyph) ->
                val active = selected == name
                val bg by animateColorAsState(if (active) Color(0xFFF0F0F1) else Color.Transparent, tween(220), label = "dockBg")
                val fg = if (active) Color(0xFF101114) else Muted
                Box(
                    Modifier.weight(1f).clip(CircleShape).background(bg)
                        .clickable { onSelect(name) }.padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(glyph, color = fg, fontSize = 18.sp)
                        Text(name, color = fg, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable private fun TodayDashboard(onNavigate: (String) -> Unit) {
    val c = LocalContext.current
    val dao = remember { Db.dao(c) }
    val scope = rememberCoroutineScope()
    val items by dao.items().collectAsState(initial = emptyList())
    val logs by dao.logs().collectAsState(initial = emptyList())
    val accounts by dao.accounts().collectAsState(initial = emptyList())
    val txns by dao.txns().collectAsState(initial = emptyList())
    val todayLogs = logs.filter { it.day == today() }.map { it.itemId }.toSet()
    val tasks = items.filter { it.kind == "Task" && logs.none { l -> l.itemId == it.id && l.day < today() } }
    val habits = items.filter { it.kind == "Habit" }
    val completed = tasks.count { it.id in todayLogs } + habits.count { it.id in todayLogs }
    val total = tasks.size + habits.size
    val month = YearMonth.now()
    val monthTx = txns.filter { YearMonth.from(LocalDate.ofEpochDay(it.day)) == month && it.category != "Transfer" }
    val balance = accounts.sumOf { it.opening } + txns.sumOf { it.paise }
    val spent = -monthTx.filter { it.paise < 0 }.sumOf { it.paise }
    val earned = monthTx.filter { it.paise > 0 }.sumOf { it.paise }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(greeting(), color = Ink, fontSize = 27.sp, fontWeight = FontWeight.SemiBold)
                Text(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM")), color = Muted, fontSize = 14.sp)
            }
            ProgressRing(completed, total)
        }
        FinancePreview(balance, earned, spent) { onNavigate("Money") }
        HabitsPreview(tasks, habits, todayLogs, logs) { id ->
            scope.launch {
                val old = logs.find { it.itemId == id && it.day == today() }
                if (old == null) dao.add(Log(id, today())) else dao.delete(old)
            }
        }
        ClockPreview()
        SystemPreview { onNavigate("System") }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("Your space, in one glance", color = Muted, fontSize = 12.sp)
            Text("MANAGE LIFE  →", color = Ink, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable { onNavigate("Life") })
        }
    }
}

private fun greeting(): String {
    val h = java.time.LocalTime.now().hour
    return when { h < 12 -> "Good morning"; h < 17 -> "Good afternoon"; else -> "Good evening" }
}

@Composable private fun ProgressRing(done: Int, total: Int) {
    val p by animateFloatAsState(if (total == 0) 0f else done.toFloat() / total, spring(stiffness = 90f), label = "progress")
    Box(Modifier.size(68.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            drawArc(Color(0xFF34363D), -90f, 360f, false, style = Stroke(6.dp.toPx()))
            drawArc(Blue, -90f, 360f * p, false, style = Stroke(6.dp.toPx(), cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$done/$total", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Ink)
            Text("TODAY", fontSize = 8.sp, color = Muted, letterSpacing = 1.sp)
        }
    }
}

@Composable private fun PremiumCard(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier.fillMaxWidth(), color = CardBg, shape = RoundedCornerShape(25.dp),
        border = BorderStroke(1.dp, CardEdge), shadowElevation = 0.dp
    ) {
        Column(Modifier.padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}

@Composable private fun CardHeading(title: String, trailing: String = "", onTrailing: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), color = Ink, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        if (trailing.isNotBlank()) Text(trailing, color = Muted, fontSize = 13.sp,
            modifier = if (onTrailing != null) Modifier.clickable { onTrailing() } else Modifier)
    }
}

@Composable private fun FinancePreview(balance: Long, income: Long, expenses: Long, open: () -> Unit) {
    PremiumCard(Modifier.clickable(onClick = open)) {
        CardHeading("▣   Finance", "THIS MONTH  ↗", open)
        Text(rupees(balance), color = Ink, fontSize = 32.sp, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            MiniMetric("↑  ${rupees(income)}", "INCOME", Green, Modifier.weight(1f))
            MiniMetric("↓  ${rupees(expenses)}", "EXPENSES", Red, Modifier.weight(1f))
            MiniMetric(rupees(income - expenses), "NET", Blue, Modifier.weight(1f))
        }
        Text("View accounts and transactions  →", color = Muted, fontSize = 12.sp)
    }
}

@Composable private fun MiniMetric(value: String, label: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(15.dp)).background(Color(0xFF1A1C21)).padding(10.dp)) {
        Text(value, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Text(label, color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
    }
}

@Composable private fun HabitsPreview(
    tasks: List<Item>, habits: List<Item>, done: Set<Long>, logs: List<Log>, toggle: (Long) -> Unit
) {
    PremiumCard {
        CardHeading("◎   Habits & Life", "${(tasks.count { it.id in done } + habits.count { it.id in done })}/${tasks.size + habits.size} TODAY")
        val shown = (tasks.take(2) + habits.take(3))
        if (shown.isEmpty()) Text("Add your first task or habit in Life.", color = Muted, fontSize = 13.sp)
        shown.forEach { item ->
            val checked = item.id in done
            Row(Modifier.fillMaxWidth().clickable { toggle(item.id) }.padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(22.dp).clip(CircleShape).background(if (checked) Green else Color.Transparent)
                    .border(1.dp, if (checked) Green else Color(0xFF555862), CircleShape), Alignment.Center) {
                    if (checked) Text("✓", color = Color(0xFF07110B), fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                Text(item.title.substringAfter(" ").takeIf { item.title.matches(Regex("^\\d{1,2}:\\d{2}\\s+.*")) } ?: item.title,
                    Modifier.padding(start = 12.dp).weight(1f), color = if (checked) Muted else Ink,
                    textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None, fontSize = 14.sp)
                Text(if (item.kind == "Task") "TASK" else "HABIT", color = Muted, fontSize = 9.sp, letterSpacing = 1.sp)
            }
            HorizontalDivider(color = CardEdge)
        }
        val counts = logs.filter { it.itemId > 0 }.groupingBy { it.day }.eachCount()
        ContributionGrid(counts, Modifier.fillMaxWidth().height(91.dp))
        val streak = currentStreak(counts)
        Text("●  $streak day streak     ${logs.count { it.itemId > 0 }} contributions", color = Green, fontSize = 12.sp)
    }
}

private fun currentStreak(counts: Map<Long, Int>): Int {
    var d = if (counts.containsKey(today())) today() else today() - 1
    var n = 0
    while (counts.containsKey(d)) { n++; d-- }
    return n
}

@Composable private fun ContributionGrid(counts: Map<Long, Int>, modifier: Modifier = Modifier, onDayClick: (LocalDate) -> Unit = {}) {
    val months = remember { (5 downTo 0).map { YearMonth.now().minusMonths(it.toLong()) } }
    Canvas(modifier.pointerInput(months, counts) {
        val cellGap = 2.dp.toPx()
        val monthGap = 7.dp.toPx()
        val labelHeight = 15.dp.toPx()
        val canvasWidth = size.width.toFloat()
        val canvasHeight = size.height.toFloat()
        detectTapGestures { tap ->
            val gridHeight = canvasHeight - labelHeight
            val weekCounts = months.map { m -> val offset = m.atDay(1).dayOfWeek.value % 7; (offset + m.lengthOfMonth() + 6) / 7 }
            val totalWeeks = weekCounts.sum()
            val cell = ((canvasWidth - monthGap * (months.size - 1) - cellGap * (totalWeeks - months.size)) / totalWeeks).coerceAtLeast(2f)
            val rowStep = (gridHeight - cellGap * 6) / 7f
            var xStart = 0f
            months.forEachIndexed { idx, month ->
                val weeks = weekCounts[idx]; val monthWidth = weeks * cell + (weeks - 1) * cellGap
                val offset = month.atDay(1).dayOfWeek.value % 7
                for (day in 1..month.lengthOfMonth()) {
                    val pos = offset + day - 1
                    val x = xStart + (pos / 7) * (cell + cellGap)
                    val y = (pos % 7) * rowStep
                    if (tap.x in x..(x + cell) && tap.y in y..(y + rowStep - cellGap)) onDayClick(month.atDay(day))
                }
                xStart += monthWidth + monthGap
            }
        }
    }) {
        val cellGap = 2.dp.toPx()
        val monthGap = 7.dp.toPx()
        val labelHeight = 15.dp.toPx()
        val gridHeight = size.height - labelHeight
        val weekCounts = months.map { month ->
            val offset = month.atDay(1).dayOfWeek.value % 7
            (offset + month.lengthOfMonth() + 6) / 7
        }
        val totalWeeks = weekCounts.sum()
        val totalMonthGaps = monthGap * (months.size - 1)
        val totalCellGaps = cellGap * (totalWeeks - months.size)
        val cell = ((size.width - totalMonthGaps - totalCellGaps) / totalWeeks).coerceAtLeast(2f)
        val rowStep = (gridHeight - cellGap * 6) / 7f
        val native = drawContext.canvas.nativeCanvas
        val labelPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(146, 147, 155)
            textSize = 10.dp.toPx()
            textAlign = android.graphics.Paint.Align.CENTER
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        }
        var xStart = 0f
        months.forEachIndexed { monthIndex, month ->
            val weeks = weekCounts[monthIndex]
            val monthWidth = weeks * cell + (weeks - 1) * cellGap
            val offset = month.atDay(1).dayOfWeek.value % 7
            for (day in 1..month.lengthOfMonth()) {
                val date = month.atDay(day)
                val week = (offset + day - 1) / 7
                val weekday = (offset + day - 1) % 7
                val count = counts[date.toEpochDay()] ?: 0
                val color = when {
                    count == 0 -> Color(0xFF25272D)
                    count == 1 -> Color(0xFF285B43)
                    count <= 3 -> Color(0xFF39865C)
                    else -> Green
                }
                val x = xStart + week * (cell + cellGap)
                val y = weekday * rowStep
                drawRoundRect(color, Offset(x, y), androidx.compose.ui.geometry.Size(cell, (rowStep - cellGap).coerceAtLeast(2f)), androidx.compose.ui.geometry.CornerRadius(3.dp.toPx()))
            }
            val label = month.format(DateTimeFormatter.ofPattern("MMM"))
            native.drawText(label, xStart + monthWidth / 2f, size.height - 2.dp.toPx(), labelPaint)
            xStart += monthWidth + monthGap
        }
    }
}

@Composable private fun ClockPreview() {
    var now by remember { mutableStateOf(java.time.LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { delay(1000); now = java.time.LocalDateTime.now() } }
    PremiumCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(now.format(DateTimeFormatter.ofPattern("h:mm")), color = Ink, fontSize = 47.sp, fontWeight = FontWeight.Light, letterSpacing = (-2).sp)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(now.format(DateTimeFormatter.ofPattern("EEE, d MMM")), color = Muted, fontSize = 13.sp)
                    Text("  ·  ${now.format(DateTimeFormatter.ofPattern("a"))}", color = Muted, fontSize = 13.sp)
                }
            }
            Box(Modifier.size(74.dp).clip(CircleShape).background(Color(0xFF1A1C21)), Alignment.Center) {
                Text("◌", color = Color(0xFF777D89), fontSize = 54.sp)
            }
        }
    }
}

@Composable private fun SystemPreview(open: () -> Unit) {
    val c = LocalContext.current
    var stats by remember { mutableStateOf(deviceStats(c)) }
    var network by remember { mutableStateOf("↓ —   ↑ —") }
    LaunchedEffect(Unit) {
        var oldRx = android.net.TrafficStats.getTotalRxBytes()
        var oldTx = android.net.TrafficStats.getTotalTxBytes()
        while (true) {
            delay(2000)
            stats = deviceStats(c)
            val rx = android.net.TrafficStats.getTotalRxBytes()
            val tx = android.net.TrafficStats.getTotalTxBytes()
            if (oldRx >= 0 && oldTx >= 0 && rx >= oldRx && tx >= oldTx) {
                network = "↓ ${formatTrafficRate((rx - oldRx) / 2)}   ↑ ${formatTrafficRate((tx - oldTx) / 2)}"
            }
            oldRx = rx; oldTx = tx
        }
    }
    val lines = stats.lines()
    PremiumCard(Modifier.clickable(onClick = open)) {
        CardHeading("⌁   System Monitor", "DETAILS  →", open)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val ram = Regex("""RAM ([\d.]+) / ([\d.]+) GB""").find(stats)
            val storage = Regex("""Disk ([\d.]+) / ([\d.]+) GB""").find(stats)
            val battery = Regex("""(\d+)%""").find(stats)?.groupValues?.get(1) ?: "—"
            SystemMini("RAM", ram?.groupValues?.get(1) ?: "—", ram?.groupValues?.get(2)?.let { "$it GB" } ?: "", Blue, Modifier.weight(1f))
            SystemMini("STORAGE", storage?.groupValues?.get(1) ?: "—", storage?.groupValues?.get(2)?.let { "$it GB" } ?: "", Muted, Modifier.weight(1f))
            SystemMini("BATTERY", "$battery%", lines.firstOrNull()?.substringAfter("%")?.trim() ?: "", Green, Modifier.weight(1f))
        }
        Text("INTERNET  ·  $network", color = Blue, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Text("Tap for device health, permissions and live readings", color = Muted, fontSize = 11.sp)
    }
}

private fun formatTrafficRate(bytesPerSecond: Long): String = when {
    bytesPerSecond >= 1_000_000 -> String.format(java.util.Locale.US, "%.1f MB/s", bytesPerSecond / 1_000_000.0)
    bytesPerSecond >= 1_000 -> String.format(java.util.Locale.US, "%.0f KB/s", bytesPerSecond / 1_000.0)
    else -> "$bytesPerSecond B/s"
}

@Composable private fun SystemMini(label: String, value: String, sub: String, color: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFF1A1C21)).padding(10.dp)) {
        Text(label, color = Muted, fontSize = 9.sp, letterSpacing = .8.sp)
        Text(value, color = color, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
        Text(sub, color = Muted, fontSize = 10.sp, maxLines = 1)
    }
}

@Composable private fun Life() {
    val c = LocalContext.current
    val dao = remember { Db.dao(c) }
    val scope = rememberCoroutineScope()
    val items by dao.items().collectAsState(initial = emptyList())
    val logs by dao.logs().collectAsState(initial = emptyList())
    var title by remember { mutableStateOf("") }
    var kind by remember { mutableStateOf("Task") }
    var monthOffset by remember { mutableIntStateOf(0) }
    val month = YearMonth.now().plusMonths(monthOffset.toLong())
    val doneToday = logs.filter { it.day == today() }.map { it.itemId }.toSet()
    val activity = logs.filter { it.itemId > 0 }.groupingBy { it.day }.eachCount()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        PageTitle("Life", "Tasks, habits, notes and important dates")
        PremiumCard {
            CardHeading("Calendar", month.format(DateTimeFormatter.ofPattern("MMMM yyyy")))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = { monthOffset-- }) { Text("‹ Previous", color = Muted) }
                TextButton(onClick = { monthOffset++ }) { Text("Next ›", color = Muted) }
            }
            CalendarGrid(month, items.filter { it.kind == "Birthday" })
        }
        PremiumCard {
            CardHeading("Contribution activity", "${activity.values.sum()} TOTAL")
            var selectedContributionDay by remember { mutableStateOf(LocalDate.now()) }
            ContributionGrid(activity, Modifier.fillMaxWidth().height(98.dp)) { selectedContributionDay = it }
            val selectedLogs = logs.filter { it.day == selectedContributionDay.toEpochDay() && it.itemId > 0 }
            val selectedTitles = selectedLogs.mapNotNull { log -> items.find { it.id == log.itemId }?.title }
            Text(selectedContributionDay.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy")), color = Ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            if (selectedTitles.isEmpty()) Text("No completed tasks or habits recorded on this day.", color = Muted, fontSize = 12.sp)
            else selectedTitles.forEach { Text("✓  $it", color = Green, fontSize = 12.sp) }
            Text("${currentStreak(activity)} day streak · Organise something every day.", color = Green, fontSize = 12.sp)
        }
        PremiumCard {
            CardHeading("Create something")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("Task", "Habit", "Note", "Birthday").forEach { k ->
                    val active = kind == k
                    FilterChip(selected = active, onClick = { kind = k }, label = { Text(k) },
                        colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF2D4939), selectedLabelColor = Green))
                }
            }
            OutlinedTextField(
                value = title, onValueChange = { title = it }, modifier = Modifier.fillMaxWidth(),
                label = { Text(when (kind) { "Birthday" -> "Name · YYYY-MM-DD"; "Task" -> "Task (optional time, e.g. 08:00 Work)"; else -> kind }) },
                singleLine = true, shape = RoundedCornerShape(15.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Green, unfocusedBorderColor = CardEdge)
            )
            Button(
                onClick = { if (title.isNotBlank()) { scope.launch { dao.add(Item(kind = kind, title = title.trim(), pinned = true)) }; title = "" } },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE9EAEC), contentColor = Color(0xFF111216)),
                shape = RoundedCornerShape(13.dp), modifier = Modifier.fillMaxWidth()
            ) { Text("＋  Add $kind", fontWeight = FontWeight.SemiBold) }
        }
        listOf("Task", "Habit", "Note", "Birthday").forEach { group ->
            val rows = items.filter { it.kind == group }
            if (rows.isNotEmpty()) PremiumCard {
                CardHeading(group + "s", "${rows.size}")
                rows.forEach { item ->
                    val checked = item.id in doneToday
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (group == "Task" || group == "Habit") {
                            Box(Modifier.size(22.dp).clip(CircleShape).background(if (checked) Green else Color.Transparent)
                                .border(1.dp, if (checked) Green else Muted, CircleShape).clickable {
                                    scope.launch { val old = logs.find { it.itemId == item.id && it.day == today() }; if (old == null) dao.add(Log(item.id, today())) else dao.delete(old) }
                                }, Alignment.Center) { if (checked) Text("✓", color = Color.Black, fontSize = 12.sp) }
                        } else Text("•", color = Blue, fontSize = 20.sp)
                        Text(item.title, Modifier.weight(1f).padding(start = 10.dp), color = if (checked) Muted else Ink,
                            textDecoration = if (checked) TextDecoration.LineThrough else TextDecoration.None, fontSize = 14.sp)
                        Text(if (item.pinned) "PINNED" else "PIN", color = Muted, fontSize = 9.sp,
                            modifier = Modifier.clickable { scope.launch { dao.update(item.copy(pinned = !item.pinned)) } }.padding(5.dp))
                        Text("×", color = Red, fontSize = 18.sp, modifier = Modifier.clickable { scope.launch { dao.delete(item) } }.padding(start = 8.dp))
                    }
                    HorizontalDivider(color = CardEdge)
                }
            }
        }
    }
}

@Composable private fun CalendarGrid(month: YearMonth, birthdays: List<Item>) {
    val first = month.atDay(1).dayOfWeek.value % 7
    val days = month.lengthOfMonth()
    val birthdayDays = birthdays.mapNotNull { item ->
        Regex("""\d{4}-(\d{2})-(\d{2})""").find(item.title)?.let { match ->
            val birthdayMonth = match.groupValues[1].toIntOrNull()
            val birthdayDay = match.groupValues[2].toIntOrNull()
            if (birthdayMonth == month.monthValue) birthdayDay else null
        }
    }.toSet()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth()) {
            listOf("S", "M", "T", "W", "T", "F", "S").forEach { Text(it, Modifier.weight(1f), color = Muted, fontSize = 11.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center) }
        }
        for (week in 0..5) {
            Row(Modifier.fillMaxWidth()) {
                for (dow in 0..6) {
                    val day = week * 7 + dow - first + 1
                    Box(Modifier.weight(1f).height(34.dp), Alignment.Center) {
                        if (day in 1..days) {
                            val isToday = month == YearMonth.now() && day == LocalDate.now().dayOfMonth
                            val birthday = day in birthdayDays
                            Box(Modifier.size(29.dp).clip(CircleShape).background(when { isToday -> Color(0xFF343E54); birthday -> Color(0xFF294A39); else -> Color.Transparent }), Alignment.Center) {
                                Text("$day", color = if (isToday || birthday) Ink else Muted, fontSize = 12.sp)
                            }
                            if (birthday) Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 1.dp).size(4.dp).clip(CircleShape).background(Green))
                        }
                    }
                }
            }
        }
        if (birthdays.isNotEmpty()) {
            birthdays.forEach { Text("🎂  ${it.title}", color = Green, fontSize = 12.sp) }
        } else Text("Add birthdays as “Name · YYYY-MM-DD” to mark them here.", color = Muted, fontSize = 11.sp)
    }
}

@Composable private fun PageTitle(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(title, color = Ink, fontSize = 27.sp, fontWeight = FontWeight.SemiBold)
        Text(subtitle, color = Muted, fontSize = 13.sp)
    }
}

@Composable private fun SystemPage(mode: String, setMode: (String) -> Unit) {
    val c = LocalContext.current
    var stats by remember { mutableStateOf(deviceStats(c)) }
    var net by remember { mutableStateOf("Network speed unavailable") }
    LaunchedEffect(Unit) {
        var oldRx = android.net.TrafficStats.getTotalRxBytes()
        var oldTx = android.net.TrafficStats.getTotalTxBytes()
        while (true) {
            delay(2000)
            stats = deviceStats(c)
            val rx = android.net.TrafficStats.getTotalRxBytes()
            val tx = android.net.TrafficStats.getTotalTxBytes()
            if (oldRx >= 0 && oldTx >= 0 && rx >= oldRx && tx >= oldTx) {
                net = "↓ ${((rx-oldRx)*8/2/1000)} kbps     ↑ ${((tx-oldTx)*8/2/1000)} kbps"
            }
            oldRx = rx; oldTx = tx
        }
    }
    val lines = stats.lines()
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        PageTitle("System", "A live snapshot of your device")
        PremiumCard {
            CardHeading("Device health", "LIVE")
            Text(lines.firstOrNull() ?: "Battery unavailable", color = Green, fontSize = 16.sp)
            lines.drop(1).forEach { Text(it, color = Ink, fontSize = 14.sp) }
        }
        PremiumCard {
            CardHeading("Network", "2 SEC REFRESH")
            Text(net, color = Blue, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text("Wi-Fi name and signal details depend on Android location and nearby-device permissions.", color = Muted, fontSize = 12.sp)
        }
        PremiumCard {
            val widgetPrefs = remember { c.getSharedPreferences("widget_appearance", android.content.Context.MODE_PRIVATE) }
            var glass by remember { mutableFloatStateOf(widgetPrefs.getInt("glass", 78).toFloat()) }
            CardHeading("Widget appearance", "GLOBAL")
            Text("Glass effect · ${glass.toInt()}%", color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Slider(value = glass, onValueChange = { glass = it }, valueRange = 0f..100f,
                onValueChangeFinished = {
                    widgetPrefs.edit().putInt("glass", glass.toInt()).apply()
                    val custom = c.getSharedPreferences("widget_custom", android.content.Context.MODE_PRIVATE).edit()
                    listOf("money", "habits", "system", "water", "contributions", "tasks", "clipboard").forEach { custom.putInt("${it}_glass", glass.toInt()) }
                    custom.apply(); refreshWidgets(c)
                })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Solid", color = Muted, fontSize = 11.sp); Text("Frosted glass", color = Muted, fontSize = 11.sp)
            }
            Text("Android home-screen widgets cannot use true live background blur. This adjusts translucency and lets your wallpaper show through.", color = Muted, fontSize = 11.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                listOf("Solid" to 0, "Frosted" to 55, "Floating" to 90).forEach { (label, value) ->
                    FilterChip(selected = glass.toInt() in (value - 8)..(value + 8), onClick = {
                        glass = value.toFloat(); widgetPrefs.edit().putInt("glass", value).apply()
                        val custom = c.getSharedPreferences("widget_custom", android.content.Context.MODE_PRIVATE).edit()
                        listOf("money", "habits", "system", "water", "contributions", "tasks", "clipboard").forEach {
                            custom.putInt("${it}_glass", value).putInt("${it}_radius", if (label == "Solid") 12 else if (label == "Frosted") 20 else 28)
                                .putString("${it}_density", if (label == "Solid") "compact" else if (label == "Frosted") "balanced" else "detailed")
                        }
                        custom.apply(); refreshWidgets(c)
                    }, label = { Text(label, fontSize = 11.sp) })
                }
            }
        }
        WidgetCustomizationControls()
        PremiumCard {
            CardHeading("Appearance")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Dark", "Light").forEach { option ->
                    FilterChip(selected = mode == option, onClick = { setMode(option) }, label = { Text(option) })
                }
            }
        }
        PremiumCard {
            CardHeading("Dynamic Island", "PERMISSIONS")
            Text("Keep the Island visible over other apps. Android requires these permissions; enable both for the full experience.", color = Muted, fontSize = 13.sp)
            Button(onClick = { c.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${c.packageName}"))) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE9EAEC), contentColor = Color(0xFF111216))) { Text("Allow overlay") }
            OutlinedButton(onClick = { c.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Notification access") }
        }
        AppOverlayRules()
    }
}

@Composable private fun WidgetCustomizationControls() {
    val c = LocalContext.current
    val prefs = remember { c.getSharedPreferences("widget_custom", android.content.Context.MODE_PRIVATE) }
    val widgets = listOf(
        "money" to "Finance", "habits" to "Habits", "system" to "System monitor",
        "water" to "Water tracker", "contributions" to "Contribution calendar",
        "tasks" to "Tasks and notes", "clipboard" to "Clipboard history"
    )
    var expanded by remember { mutableStateOf("money") }
    var revision by remember { mutableIntStateOf(0) }
    fun save(key: String, value: Any) {
        prefs.edit().apply {
            when (value) { is Int -> putInt(key, value); is String -> putString(key, value); is Boolean -> putBoolean(key, value) }
        }.apply()
        revision++
        refreshWidgets(c)
    }
    PremiumCard {
        CardHeading("Customize each widget", "PER WIDGET")
        Text("Choose a preset, then fine-tune glass, accent, corner shape and density independently.", color = Muted, fontSize = 12.sp)
        widgets.forEach { (key, title) ->
            val isOpen = expanded == key
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().clickable { expanded = if (isOpen) "" else key }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(title, Modifier.weight(1f), color = Ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    Text(if (isOpen) "−" else "+", color = Muted, fontSize = 20.sp)
                }
                if (isOpen) {
                    var glass by remember(key, revision) { mutableFloatStateOf(prefs.getInt("${key}_glass", 78).toFloat()) }
                    var radius by remember(key, revision) { mutableFloatStateOf(prefs.getInt("${key}_radius", 20).toFloat()) }
                    Text("Glass · ${glass.toInt()}%", color = Muted, fontSize = 12.sp)
                    Slider(value = glass, onValueChange = { glass = it }, valueRange = 0f..100f,
                        onValueChangeFinished = { save("${key}_glass", glass.toInt()) })
                    Text("Corner radius · ${radius.toInt()} dp", color = Muted, fontSize = 12.sp)
                    Slider(value = radius, onValueChange = { radius = it }, valueRange = 12f..28f, steps = 1,
                        onValueChangeFinished = { save("${key}_radius", radius.toInt()) })
                    Text("Accent", color = Muted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        listOf("green" to Green, "blue" to Blue, "amber" to Color(0xFFE6B86A), "white" to Ink).forEach { (name, color) ->
                            FilterChip(selected = (prefs.getString("${key}_accent", "green") == name),
                                onClick = { save("${key}_accent", name) }, label = { Text(name.replaceFirstChar { it.uppercase() }, fontSize = 10.sp) },
                                leadingIcon = { Box(Modifier.size(8.dp).background(color, CircleShape)) })
                        }
                    }
                    Text("Content density", color = Muted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("compact", "balanced", "detailed").forEach { option ->
                            FilterChip(selected = prefs.getString("${key}_density", "balanced") == option,
                                onClick = { save("${key}_density", option) }, label = { Text(option.replaceFirstChar { it.uppercase() }, fontSize = 10.sp) })
                        }
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Show widget contents", Modifier.weight(1f), color = Ink, fontSize = 12.sp)
                        Switch(checked = prefs.getBoolean("${key}_visible", true), onCheckedChange = { save("${key}_visible", it) })
                    }
                }
            }
            Divider(color = CardEdge)
        }
    }
}

@Composable private fun AppOverlayRules() {
    val c = LocalContext.current
    val prefs = remember { c.getSharedPreferences("island_rules", android.content.Context.MODE_PRIVATE) }
    var refresh by remember { mutableIntStateOf(0) }
    val apps = remember {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        c.packageManager.queryIntentActivities(intent, 0)
            .map { it.activityInfo.applicationInfo }
            .distinctBy { it.packageName }
            .filter { it.packageName != c.packageName }
            .map { it.packageName to c.packageManager.getApplicationLabel(it).toString() }
            .sortedBy { it.second.lowercase() }
    }
    PremiumCard {
        CardHeading("App overlay rules", "PER-APP")
        Text("Choose how each app appears in the Island. Tap an app to cycle: Full → Compact → Blocked.", color = Muted, fontSize = 12.sp)
        Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            apps.forEach { (pkg, label) ->
                val rule = prefs.getString(pkg, "full") ?: "full"
                Row(Modifier.fillMaxWidth().clickable {
                    val next = when (rule) { "full" -> "compact"; "compact" -> "blocked"; else -> "full" }
                    prefs.edit().putString(pkg, next).apply(); refresh++
                }.padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(label, color = Ink, fontSize = 13.sp, maxLines = 1)
                        Text(pkg, color = Muted, fontSize = 10.sp, maxLines = 1)
                    }
                    val (caption, tint) = when (rule) {
                        "compact" -> "COMPACT" to Blue
                        "blocked" -> "BLOCKED" to Red
                        else -> "FULL" to Green
                    }
                    Text(caption, color = tint, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                }
                HorizontalDivider(color = CardEdge)
            }
        }
    }
}

// Shared compact components used by the Finance screen.
@Composable fun Panel(title: String, trailing: String = "", content: @Composable ColumnScope.() -> Unit) {
    PremiumCard {
        CardHeading(title, trailing)
        content()
    }
}

@Composable fun Chips(all: List<String>, picked: String, pick: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        all.forEach { value ->
            FilterChip(
                selected = value == picked,
                onClick = { pick(value) },
                label = { Text(value, fontSize = 12.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Color(0xFF294A39),
                    selectedLabelColor = Green,
                    labelColor = Muted
                )
            )
        }
    }
}

@Composable fun Field(value: String, label: String, change: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = change, modifier = Modifier.fillMaxWidth(),
        label = { Text(label) }, singleLine = true, shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = Green, unfocusedBorderColor = CardEdge,
            focusedLabelColor = Green, cursorColor = Green
        )
    )
}
