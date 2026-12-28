package com.lifeos

import android.content.Context
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale

private data class MoneyCategory(val emoji: String, val color: Color)
private val moneyCats = linkedMapOf(
    "Food" to MoneyCategory("🍔", Color(0xFFFFA45B)),
    "Transport" to MoneyCategory("🚕", Color(0xFF64C9E8)),
    "Shopping" to MoneyCategory("🛍", Color(0xFFC09BFF)),
    "Bills" to MoneyCategory("🧾", Color(0xFFFFD166)),
    "Health" to MoneyCategory("✚", Color(0xFFFF7185)),
    "Education" to MoneyCategory("📚", Color(0xFF65C98B)),
    "Other" to MoneyCategory("◈", Color(0xFF9A9DA8))
)
private val MInk = Color(0xFFF2F2F3)
private val MMuted = Color(0xFF92939B)
private val MGreen = Color(0xFF65C98B)
private val MRed = Color(0xFFE87983)
private val MCard = Color(0xFF111216)
private val MPanel = Color(0xFF1A1C21)
private val MEdge = Color(0xFF292B31)

@Composable fun Money() {
    val context = LocalContext.current
    val dao = Db.dao(context)
    val scope = rememberCoroutineScope()
    val prefs = context.getSharedPreferences("money", Context.MODE_PRIVATE)
    val accounts by remember { dao.accounts() }.collectAsState(emptyList())
    val transactions by remember { dao.txns() }.collectAsState(emptyList())

    var monthOffset by remember { mutableIntStateOf(0) }
    var amountText by remember { mutableStateOf("") }
    var transferTarget by remember { mutableStateOf("") }
    var accountName by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Food") }
    var newAccountName by remember { mutableStateOf("") }
    var accountOpening by remember { mutableStateOf("") }
    var budgetText by remember { mutableStateOf(if (prefs.getLong("budget", 0L) == 0L) "" else (prefs.getLong("budget", 0L) / 100.0).toString()) }
    val monthlyBudget = budgetText.toBigDecimalOrNull()?.abs()?.movePointRight(2)?.toLong() ?: 0L
    var search by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("All") }
    var showAdd by remember { mutableStateOf(false) }
    var showAccounts by remember { mutableStateOf(false) }

    val month = YearMonth.now().minusMonths(monthOffset.toLong())
    val monthTransactions = transactions.filter { runCatching { YearMonth.from(LocalDate.ofEpochDay(it.day)) == month }.getOrDefault(false) }
    val monthNonTransfers = monthTransactions.filter { it.category != "Transfer" }
    val expenses = -monthNonTransfers.filter { it.paise < 0 }.sumOf { it.paise }
    val income = monthNonTransfers.filter { it.paise > 0 }.sumOf { it.paise }
    val net = income - expenses
    val todayExpenses = -transactions.filter { it.day == today() && it.paise < 0 && it.category != "Transfer" }.sumOf { it.paise }
    val totalBalance = accounts.sumOf { a -> a.opening + transactions.filter { it.accountId == a.id }.sumOf { it.paise } }
    val savingsRate = if (income > 0) ((net.coerceAtLeast(0) * 100) / income).toInt() else 0
    val categoryTotals = monthNonTransfers.filter { it.paise < 0 }.groupBy { it.category }.mapValues { (_, rows) -> -rows.sumOf { it.paise } }.toList().sortedByDescending { it.second }
    val account = accounts.firstOrNull { it.name == accountName } ?: accounts.firstOrNull()
    val parsedAmount = amountText.trim().replace(",", "").toBigDecimalOrNull()?.abs()?.movePointRight(2)?.toLong()
    val visibleTransactions = monthTransactions.filter { txn ->
        val catMatches = filter == "All" || txn.category == filter || (filter == "Income" && txn.paise > 0 && txn.category != "Transfer") || (filter == "Expenses" && txn.paise < 0 && txn.category != "Transfer")
        val accountLabel = accounts.firstOrNull { it.id == txn.accountId }?.name.orEmpty()
        val queryMatches = search.isBlank() || txn.category.contains(search, true) || accountLabel.contains(search, true) || rupees(txn.paise).contains(search, true)
        catMatches && queryMatches
    }.sortedByDescending { it.day }

    fun saveTransaction(value: Long, cat: String) {
        val selected = account ?: return
        scope.launch { dao.add(Txn(accountId = selected.id, paise = value, category = cat, day = today())) }
        amountText = ""; showAdd = false
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Balance hero
        Surface(color = MCard, shape = RoundedCornerShape(25.dp), border = androidx.compose.foundation.BorderStroke(1.dp, MEdge), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(19.dp), verticalArrangement = Arrangement.spacedBy(15.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("TOTAL NET WORTH", color = MMuted, fontSize = 10.sp, letterSpacing = 1.5.sp, fontWeight = FontWeight.SemiBold)
                        Text(rupees(totalBalance), color = MInk, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                    }
                    Surface(color = Color(0xFF202A24), shape = RoundedCornerShape(13.dp)) {
                        Text("${accounts.size} account${if (accounts.size == 1) "" else "s"}", Modifier.padding(horizontal = 11.dp, vertical = 8.dp), color = MGreen, fontSize = 11.sp)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    MoneyMetric("TODAY", rupees(todayExpenses), MRed, Modifier.weight(1f))
                    MoneyMetric("INCOME · ${month.month.name.take(3)}", rupees(income), MGreen, Modifier.weight(1f))
                    MoneyMetric("SPENT · ${month.month.name.take(3)}", rupees(expenses), MRed, Modifier.weight(1f))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Account balances", color = MMuted, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { showAccounts = !showAccounts }) { Text(if (showAccounts) "Hide" else "Manage", color = MGreen) }
                }
                if (showAccounts) {
                    accounts.forEach { a ->
                        val balance = a.opening + transactions.filter { it.accountId == a.id }.sumOf { it.paise }
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(MGreen))
                            Text(a.name, Modifier.weight(1f).padding(start = 9.dp), color = MInk, fontSize = 12.sp)
                            Text(rupees(balance), color = MInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (accounts.isEmpty()) Text("Add an account below to start tracking your money.", color = MMuted, fontSize = 11.sp)
                }
            }
        }

        // Month summary and budget
        Surface(color = MCard, shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.dp, MEdge), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("MONTHLY OVERVIEW", color = MMuted, fontSize = 10.sp, letterSpacing = 1.4.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { if (monthOffset < 24) monthOffset++ }) { Text("‹", color = MInk, fontSize = 20.sp) }
                    Text(month.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)), color = MInk, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    TextButton(enabled = monthOffset > 0, onClick = { monthOffset-- }) { Text("›", color = if (monthOffset > 0) MInk else MMuted, fontSize = 20.sp) }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Net cash flow", color = MMuted, fontSize = 11.sp); Text(rupees(net), color = if (net >= 0) MGreen else MRed, fontSize = 23.sp, fontWeight = FontWeight.Bold) }
                    Column(horizontalAlignment = Alignment.End) { Text("Savings rate", color = MMuted, fontSize = 11.sp); Text("$savingsRate%", color = MInk, fontSize = 21.sp, fontWeight = FontWeight.SemiBold) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f).background(MPanel, RoundedCornerShape(13.dp)).padding(11.dp)) { Text("INCOME", color = MMuted, fontSize = 9.sp); Text(rupees(income), color = MGreen, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                    Column(Modifier.weight(1f).background(MPanel, RoundedCornerShape(13.dp)).padding(11.dp)) { Text("EXPENSES", color = MMuted, fontSize = 9.sp); Text(rupees(expenses), color = MRed, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
                }
                if (monthlyBudget > 0L) {
                    val ratio = (expenses.toFloat() / monthlyBudget.toFloat()).coerceIn(0f, 1f)
                    Row(verticalAlignment = Alignment.CenterVertically) { Text("Monthly spending limit", color = MInk, fontSize = 12.sp, modifier = Modifier.weight(1f)); Text("${(expenses * 100 / monthlyBudget).coerceAtLeast(0)}%", color = if (expenses > monthlyBudget) MRed else MGreen, fontSize = 11.sp) }
                    LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth().height(7.dp).clip(CircleShape), color = if (expenses > monthlyBudget) MRed else MGreen, trackColor = MPanel)
                    Text(if (expenses > monthlyBudget) "${rupees(expenses - monthlyBudget)} over your limit" else "${rupees(monthlyBudget - expenses)} remaining of ${rupees(monthlyBudget)}", color = if (expenses > monthlyBudget) MRed else MMuted, fontSize = 10.sp)
                } else Text("Set a monthly spending limit in the budget controls below.", color = MMuted, fontSize = 10.sp)
            }
        }

        // Category analytics
        if (expenses > 0L) {
            Surface(color = MCard, shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.dp, MEdge), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("SPENDING BREAKDOWN", color = MMuted, fontSize = 10.sp, letterSpacing = 1.4.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Canvas(Modifier.size(142.dp).padding(8.dp)) {
                            var start = -90f
                            categoryTotals.forEach { (key, value) ->
                                val sweep = 360f * value.toFloat() / expenses.toFloat()
                                drawArc(moneyCats[key]?.color ?: MMuted, start, sweep, false, style = Stroke(width = 19.dp.toPx(), cap = StrokeCap.Butt))
                                start += sweep
                            }
                        }
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                            categoryTotals.take(5).forEach { (key, value) ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(7.dp).clip(CircleShape).background(moneyCats[key]?.color ?: MMuted))
                                    Text(key, Modifier.weight(1f).padding(start = 7.dp), color = MMuted, fontSize = 10.sp)
                                    Text("${value * 100 / expenses}%", color = MInk, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    categoryTotals.forEach { (key, value) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${moneyCats[key]?.emoji ?: "◈"}  $key", Modifier.weight(1f), color = MInk, fontSize = 11.sp)
                            Text(rupees(value), color = MInk, fontSize = 11.sp)
                        }
                    }
                }
            }
        }

        // Quick add form
        Surface(color = MCard, shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.dp, MEdge), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(11.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("QUICK ENTRY", color = MMuted, fontSize = 10.sp, letterSpacing = 1.4.sp); Text("Add a transaction", color = MInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
                    TextButton(onClick = { showAdd = !showAdd }) { Text(if (showAdd) "Close" else "${if (parsedAmount != null) "Continue" else "Add"}  +", color = MGreen) }
                }
                if (showAdd) {
                    OutlinedTextField(amountText, { amountText = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Amount (₹)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), colors = moneyFieldColors())
                    Text("ACCOUNT", color = MMuted, fontSize = 9.sp, letterSpacing = 1.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        accounts.forEach { a -> FilterChip(selected = (account?.id == a.id), onClick = { accountName = a.name }, label = { Text(a.name) }) }
                    }
                    Text("CATEGORY", color = MMuted, fontSize = 9.sp, letterSpacing = 1.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        moneyCats.keys.toList().chunked(4).forEach { row ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { row.forEach { key -> FilterChip(selected = category == key, onClick = { category = key }, label = { Text("${moneyCats[key]?.emoji} $key", fontSize = 10.sp) }) } }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { if (account != null && parsedAmount != null && parsedAmount > 0L) saveTransaction(-parsedAmount, category) }, enabled = account != null && parsedAmount != null && parsedAmount > 0L, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = MRed, contentColor = Color(0xFF171014))) { Text("Expense") }
                        Button(onClick = { if (account != null && parsedAmount != null && parsedAmount > 0L) saveTransaction(parsedAmount, "Income") }, enabled = account != null && parsedAmount != null && parsedAmount > 0L, modifier = Modifier.weight(1f), colors = ButtonDefaults.buttonColors(containerColor = MGreen, contentColor = Color(0xFF07110B))) { Text("Income") }
                    }
                    val destinations = accounts.filter { it.id != account?.id }
                    if (destinations.isNotEmpty()) {
                        Text("TRANSFER TO", color = MMuted, fontSize = 9.sp, letterSpacing = 1.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            destinations.forEach { destination -> FilterChip(selected = transferTarget == destination.name, onClick = { transferTarget = destination.name }, label = { Text(destination.name) }) }
                        }
                        OutlinedButton(onClick = {
                            val target = destinations.firstOrNull { it.name == transferTarget } ?: destinations.first()
                            if (account != null && parsedAmount != null && parsedAmount > 0L) {
                                scope.launch {
                                    dao.add(Txn(accountId = account.id, paise = -parsedAmount, category = "Transfer", day = today()))
                                    dao.add(Txn(accountId = target.id, paise = parsedAmount, category = "Transfer", day = today()))
                                }
                                amountText = ""; showAdd = false
                            }
                        }, enabled = account != null && parsedAmount != null && parsedAmount > 0L, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.outlinedButtonColors(contentColor = MInk)) { Text("Move money between accounts") }
                    }
                    if (accounts.isEmpty()) Text("Create an account first below.", color = MRed, fontSize = 11.sp)
                }
            }
        }

        // Budget and accounts controls
        Surface(color = MCard, shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.dp, MEdge), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Text("BUDGET & ACCOUNTS", color = MMuted, fontSize = 10.sp, letterSpacing = 1.4.sp)
                OutlinedTextField(budgetText, { budgetText = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Monthly spending limit (₹)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), colors = moneyFieldColors())
                Button(onClick = { prefs.edit().putLong("budget", monthlyBudget).apply() }, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE9EAEC), contentColor = Color(0xFF111216))) { Text("Save monthly budget") }
                Divider(color = MEdge)
                OutlinedTextField(newAccountName, { newAccountName = it }, modifier = Modifier.fillMaxWidth(), label = { Text("New account name") }, singleLine = true, colors = moneyFieldColors())
                OutlinedTextField(accountOpening, { accountOpening = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Opening balance (₹)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), colors = moneyFieldColors())
                Button(onClick = {
                    if (newAccountName.isNotBlank()) {
                        val opening = accountOpening.toBigDecimalOrNull()?.abs()?.movePointRight(2)?.toLong() ?: 0L
                        scope.launch { dao.add(Account(name = newAccountName.trim(), opening = opening)) }
                        accountName = newAccountName.trim(); newAccountName = ""; accountOpening = ""
                    }
                }, enabled = newAccountName.isNotBlank(), modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = MPanel, contentColor = MInk)) { Text("+ Create account") }
            }
        }

        // Transactions list with search and filters
        Surface(color = MCard, shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.dp, MEdge), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("TRANSACTIONS", color = MMuted, fontSize = 10.sp, letterSpacing = 1.4.sp, modifier = Modifier.weight(1f))
                    Text("${visibleTransactions.size} shown", color = MMuted, fontSize = 10.sp)
                }
                OutlinedTextField(search, { search = it }, modifier = Modifier.fillMaxWidth(), label = { Text("Search category or account") }, singleLine = true, colors = moneyFieldColors())
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("All", "Expenses", "Income", "Food", "Transport", "Shopping", "Bills", "Health", "Education", "Other", "Transfer").forEach { item -> FilterChip(selected = filter == item, onClick = { filter = item }, label = { Text(item, fontSize = 10.sp) }) }
                }
                if (visibleTransactions.isEmpty()) Text("No transactions match this view yet.", color = MMuted, fontSize = 12.sp, modifier = Modifier.padding(vertical = 12.dp))
                visibleTransactions.forEach { txn ->
                    val day = runCatching { LocalDate.ofEpochDay(txn.day).format(DateTimeFormatter.ofPattern("dd MMM yyyy")) }.getOrDefault("Unknown date")
                    val accountLabel = accounts.firstOrNull { it.id == txn.accountId }?.name ?: "Account"
                    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        Surface(color = MPanel, shape = RoundedCornerShape(12.dp), modifier = Modifier.size(39.dp)) {
                            Box(contentAlignment = Alignment.Center) { Text(if (txn.category == "Income") "↗" else if (txn.category == "Transfer") "⇄" else moneyCats[txn.category]?.emoji ?: "◈", color = if (txn.paise < 0) MRed else MGreen, fontSize = 17.sp) }
                        }
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(txn.category, color = MInk, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text("$accountLabel · $day", color = MMuted, fontSize = 9.sp)
                        }
                        Text((if (txn.paise > 0) "+" else "−") + rupees(kotlin.math.abs(txn.paise)), color = if (txn.paise < 0) MRed else MGreen, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("×", Modifier.clickable { scope.launch { dao.delete(txn) } }.padding(start = 10.dp, end = 2.dp), color = MMuted, fontSize = 17.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable private fun MoneyMetric(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(modifier.background(MPanel, RoundedCornerShape(13.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, color = MMuted, fontSize = 8.sp, letterSpacing = .5.sp, maxLines = 1)
        Text(value, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable private fun moneyFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedTextColor = MInk, unfocusedTextColor = MInk,
    focusedBorderColor = MGreen, unfocusedBorderColor = MEdge,
    focusedLabelColor = MGreen, unfocusedLabelColor = MMuted,
    cursorColor = MGreen
)
