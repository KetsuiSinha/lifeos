package com.lifeos

import android.content.Context
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth

private val cats = mapOf("Food" to ("🍔" to Color(0xFFFF9F5A)), "Transport" to ("🚕" to Color(0xFF64D2FF)),
    "Shopping" to ("🛍" to Color(0xFFBF8CFF)), "Bills" to ("🧾" to Color(0xFFFFD166)), "Health" to ("💊" to Color(0xFFFF6B81)),
    "Education" to ("📚" to Color(0xFF5FD38D)), "Other" to ("📦" to Color.Gray))

@Composable fun Money() {
    val c = LocalContext.current; val dao = Db.dao(c); val scope = rememberCoroutineScope()
    val prefs = c.getSharedPreferences("money", Context.MODE_PRIVATE)
    val accounts by remember { dao.accounts() }.collectAsState(emptyList())
    val txns by remember { dao.txns() }.collectAsState(emptyList())
    var back by remember { mutableStateOf(0L) }
    var amount by remember { mutableStateOf("") }; var name by remember { mutableStateOf("") }
    var cat by remember { mutableStateOf("Food") }; var acc by remember { mutableStateOf("") }
    var budget by remember { mutableStateOf(prefs.getLong("budget", 0)) }
    val month = YearMonth.now().minusMonths(back)
    val list = txns.filter { YearMonth.from(LocalDate.ofEpochDay(it.day)) == month }
    val real = list.filter { it.category != "Transfer" }
    val spent = -real.filter { it.paise < 0 }.sumOf { it.paise }
    val todaySpent = -txns.filter { it.day == today() && it.paise < 0 && it.category != "Transfer" }.sumOf { it.paise }
    val earned = real.filter { it.paise > 0 }.sumOf { it.paise }
    val total = accounts.sumOf { it.opening } + txns.sumOf { it.paise }
    val account = accounts.find { it.name == acc } ?: accounts.firstOrNull()
    val paise = amount.toBigDecimalOrNull()?.abs()?.movePointRight(2)?.toLong()
    val grow = remember(total, back) { Animatable(0f) }
    LaunchedEffect(grow) { grow.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    fun add(vararg t: Txn) { scope.launch { t.forEach { dao.add(it) } }; amount = "" }

    Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Panel("Total balance", "${accounts.size} ACCOUNTS") {
            Text(rupees((total * grow.value.toDouble()).toLong()), fontSize = 36.sp, color = Color(0xFFF2F2F3))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f).background(Color(0xFF1A1C21), RoundedCornerShape(14.dp)).padding(11.dp)) {
                    Text("TODAY'S SPENDING", fontSize = 9.sp, color = Color(0xFF92939B), letterSpacing = 1.sp)
                    Text(rupees(todaySpent), color = Color(0xFFE87983), fontSize = 17.sp)
                }
                Column(Modifier.weight(1f).background(Color(0xFF1A1C21), RoundedCornerShape(14.dp)).padding(11.dp)) {
                    Text("MONTHLY NET", fontSize = 9.sp, color = Color(0xFF92939B), letterSpacing = 1.sp)
                    Text(rupees(earned - spent), color = Color(0xFF65C98B), fontSize = 17.sp)
                }
            }
            accounts.forEach { a ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(a.name, color = Color(0xFF92939B))
                    Text(rupees(a.opening + txns.filter { it.accountId == a.id }.sumOf { it.paise }), color = Color(0xFFF2F2F3))
                }
            }
        }
        Panel(month.month.name.lowercase().replaceFirstChar { it.uppercase() } + " ${month.year}") {
            Row { TextButton({ back++ }) { Text("‹ Previous") }; Spacer(Modifier.weight(1f)); if (back > 0) TextButton({ back-- }) { Text("Next ›") } }
            Text("▲ Earned ${rupees(earned)}", color = Color(GREEN))
            Text("▼ Spent ${rupees(spent)}", color = Color(RED))
            if (budget > 0) {
                LinearProgressIndicator(progress = { (spent.toFloat() / budget).coerceIn(0f, 1f) * grow.value }, modifier = Modifier.fillMaxWidth(), color = Color(if (spent > budget) RED else GREEN))
                Text(if (spent > budget) "${rupees(spent - budget)} over budget" else "${rupees(budget - spent)} left of ${rupees(budget)}")
            }
        }
        if (spent > 0) Panel("Where it went") {
            val parts = real.filter { it.paise < 0 }.groupBy { it.category }.mapValues { e -> -e.value.sumOf { it.paise } }.toList().sortedByDescending { it.second }
            Canvas(Modifier.size(140.dp).padding(12.dp)) {
                var start = -90f
                parts.forEach { (k, v) -> val sweep = 360f * v / spent * grow.value
                    drawArc(cats[k]?.second ?: Color.Gray, start, sweep, false, style = Stroke(22.dp.toPx())); start += sweep }
            }
            parts.forEach { (k, v) -> Text("${cats[k]?.first ?: "📦"} $k  ${rupees(v)}  (${v * 100 / spent}%)", color = cats[k]?.second ?: Color.Gray) }
        }
        Panel("Add") {
            Field(amount, "Amount") { amount = it }
            Chips(accounts.map { it.name }, account?.name ?: "") { acc = it }
            Chips(cats.keys.toList(), cat) { cat = it }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ if (account != null && paise != null) add(Txn(accountId = account.id, paise = -paise, category = cat, day = today())) }) { Text("Expense") }
                Button({ if (account != null && paise != null) add(Txn(accountId = account.id, paise = paise, category = "Income", day = today())) }) { Text("Income") }
            }
            OutlinedButton({ paise?.let { budget = it; prefs.edit().putLong("budget", it).apply(); amount = "" } }) { Text("Set monthly budget") }
            accounts.filter { it.id != account?.id }.forEach { to -> TextButton({ if (account != null && paise != null) add(
                Txn(accountId = account.id, paise = -paise, category = "Transfer", day = today()),
                Txn(accountId = to.id, paise = paise, category = "Transfer", day = today())) }) { Text("Transfer to ${to.name}") } }
            Field(name, "New account name") { name = it }
            OutlinedButton({ if (name.isNotBlank()) { val a = Account(name = name, opening = paise ?: 0); scope.launch { dao.add(a) }; name = ""; amount = "" } }) { Text("Add account (amount = opening)") }
        }
        list.groupBy { it.day }.toSortedMap(reverseOrder()).forEach { (day, rows) ->
            Panel(LocalDate.ofEpochDay(day).let { "${it.dayOfMonth} ${it.month.name.take(3)}" }) {
                rows.forEach { t -> Row(Modifier.fillMaxWidth()) {
                    Text("${cats[t.category]?.first ?: "💰"} ${t.category}", Modifier.weight(1f))
                    Text(rupees(t.paise), color = Color(if (t.paise < 0) RED else GREEN))
                    Text("  ✕", Modifier.clickable { scope.launch { dao.delete(t) } })
                } }
            }
        }
    }
}
