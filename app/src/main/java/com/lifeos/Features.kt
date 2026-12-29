package com.lifeos

import android.content.ClipboardManager
import android.content.Context
import android.app.Activity
import android.app.NotificationManager
import android.provider.Settings
import android.app.KeyguardManager
import android.content.Intent
import android.media.AudioManager
import android.media.AudioDeviceInfo
import android.os.BatteryManager
import android.widget.DatePicker
import android.app.DatePickerDialog
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val FInk = Color(0xFFF2F2F3)
private val FMuted = Color(0xFF92939B)
private val FGreen = Color(0xFF65C98B)
private val FBlue = Color(0xFF8AA9E8)
private val FCard = Color(0xFF111216)
private val FEdge = Color(0xFF292B31)

private fun Context.featurePrefs() = getSharedPreferences("lifeos_features", Context.MODE_PRIVATE)
private fun readArray(c: Context, key: String): JSONArray = runCatching { JSONArray(c.featurePrefs().getString(key, "[]")) }.getOrElse { JSONArray() }
private fun writeArray(c: Context, key: String, a: JSONArray) { c.featurePrefs().edit().putString(key, a.toString()).apply() }

@Composable
fun FeaturesHub() {
    val c = LocalContext.current
    val prefs = remember { c.featurePrefs() }
    var refresh by remember { mutableIntStateOf(0) }
    var quickNote by remember { mutableStateOf("") }
    var capsuleText by remember { mutableStateOf("") }
    var capsuleDate by remember { mutableStateOf(LocalDate.now().plusDays(7)) }
    var subName by remember { mutableStateOf("") }
    var subCost by remember { mutableStateOf("") }
    var subCycle by remember { mutableStateOf("Monthly") }
    var packageName by remember { mutableStateOf("") }
    var appRule by remember { mutableStateOf("compact") }
    var appPriority by remember { mutableStateOf("normal") }
    var snooze by remember { mutableStateOf(prefs.getInt("snooze_minutes", 15)) }
    var waterEnabled by remember { mutableStateOf(prefs.getBoolean("water_reminders_enabled", false)) }
    var waterInterval by remember { mutableIntStateOf(prefs.getInt("water_interval_minutes", 60).coerceIn(15, 240)) }
    var timerRunning by remember { mutableStateOf(prefs.getBoolean("lifeos_timer_running", false)) }
    var focusMinutes by remember { mutableIntStateOf(prefs.getInt("focus_minutes", 45)) }
    var focusActive by remember { mutableStateOf(prefs.getBoolean("focus_active", false)) }
    var gaming by remember { mutableStateOf(prefs.getBoolean("gaming_mode", false)) }
    var islandOnly by remember { mutableStateOf(prefs.getBoolean("island_only_mode", false)) }
    var islandOnlyMessage by remember { mutableStateOf("Normal Android notification banners are currently unchanged.") }
    var travel by remember { mutableStateOf(prefs.getBoolean("travel_mode", false)) }
    var clipboardMessage by remember { mutableStateOf("Clipboard vault is local to this device") }
    var vaultSite by remember { mutableStateOf("") }
    var vaultUser by remember { mutableStateOf("") }
    var vaultPass by remember { mutableStateOf("") }
    var vaultMessage by remember { mutableStateOf("Encrypted with Android Keystore") }
    var pendingSecret by remember { mutableStateOf("") }
    var revealedPassword by remember { mutableStateOf("") }
    var revealedSite by remember { mutableStateOf("") }
    val unlockLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK && pendingSecret.isNotBlank()) {
            runCatching { revealedPassword = PasswordCrypto.decrypt(c, pendingSecret); vaultMessage = "Authenticated · password revealed" }
                .onFailure { vaultMessage = "Unable to decrypt this entry on this device" }
        } else vaultMessage = "Authentication cancelled"
    }
    var syncEndpoint by remember { mutableStateOf(prefs.getString("sync_endpoint", "") ?: "") }
    var syncInfo by remember { mutableStateOf("No sync provider configured") }
    val notes = remember(refresh) { readArray(c, "quick_notes") }
    val capsules = remember(refresh) { readArray(c, "capsules") }
    val subscriptions = remember(refresh) { readArray(c, "subscriptions") }
    val clips = remember(refresh) { readArray(c, "clipboard_vault") }
    val habits = remember(refresh) { readArray(c, "habit_entries") }
    val vault = remember(refresh) { readArray(c, "password_entries") }
    val rules = remember(refresh) { c.getSharedPreferences("island_rules", Context.MODE_PRIVATE).all }
    val audio = remember { c.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val audioDevices = audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    val earbuds = audioDevices.filter { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }
    val battery = remember { c.registerReceiver(null, android.content.IntentFilter(Intent.ACTION_BATTERY_CHANGED)) }
    val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
    val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
    val percent = if (level >= 0 && scale > 0) level * 100 / scale else -1
    val plugged = (battery?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
    val scope = rememberCoroutineScope()

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(13.dp)) {
        Text("Personal tools", color = FInk, fontSize = 27.sp, fontWeight = FontWeight.SemiBold)
        Text("Small utilities that keep your day moving.", color = FMuted, fontSize = 13.sp)

        FeatureCard("Quick capture", "Save a thought before you lose it") {
            OutlinedTextField(quickNote, { quickNote = it }, Modifier.fillMaxWidth(), placeholder = { Text("Write a note, idea or link…") }, minLines = 2)
            FButton("Save to inbox") {
                if (quickNote.isNotBlank()) { val a = readArray(c, "quick_notes"); a.put(JSONObject().put("text", quickNote.trim()).put("created", System.currentTimeMillis())); writeArray(c, "quick_notes", a); quickNote = ""; refresh++ }
            }
            if (notes.length() > 0) {
                Text("INBOX · ${notes.length()}", color = FMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                for (i in (notes.length() - 1 downTo maxOf(0, notes.length() - 3))) Text("•  ${notes.optJSONObject(i)?.optString("text")}", color = FInk, fontSize = 13.sp)
            }
        }

        FeatureCard("Clipboard vault", "Capture copied text while LifeOS is open") {
            Text(clipboardMessage, color = FMuted, fontSize = 12.sp)
            FButton("Save current clipboard") {
                val cm = c.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val text = cm.primaryClip?.getItemAt(0)?.coerceToText(c)?.toString().orEmpty()
                if (text.isNotBlank()) { val a = readArray(c, "clipboard_vault"); a.put(JSONObject().put("text", text).put("time", System.currentTimeMillis())); while (a.length() > 50) a.remove(0); writeArray(c, "clipboard_vault", a); refreshWidgets(c); clipboardMessage = "Saved locally · ${a.length()} entries"; refresh++ } else clipboardMessage = "Clipboard is empty"
            }
            if (clips.length() > 0) Text("${clips.length()} saved snippets · newest: ${clips.optJSONObject(clips.length()-1)?.optString("text")?.take(72)}", color = FMuted, fontSize = 12.sp)
        }

        FeatureCard("Water reminders on Island", "Show a hydration prompt at the interval you choose") {
            FSwitch("Enable Island water reminders", waterEnabled) { enabled ->
                waterEnabled = enabled
                prefs.edit().putBoolean("water_reminders_enabled", enabled).putLong("water_next_at", if (enabled) System.currentTimeMillis() + waterInterval * 60_000L else 0L).apply()
                c.sendBroadcast(Intent("com.lifeos.WATER_SETTINGS_CHANGED").setPackage(c.packageName))
            }
            Text("Reminder interval · ${waterInterval} minutes", color = FInk, fontSize = 12.sp)
            Slider(value = waterInterval.toFloat(), onValueChange = { waterInterval = (it / 5f).toInt() * 5 }, valueRange = 15f..240f, steps = 44)
            FButton("Save water interval") {
                prefs.edit().putInt("water_interval_minutes", waterInterval).putLong("water_next_at", if (waterEnabled) System.currentTimeMillis() + waterInterval * 60_000L else 0L).apply()
                c.sendBroadcast(Intent("com.lifeos.WATER_SETTINGS_CHANGED").setPackage(c.packageName))
            }
            Text("The Island reminder stays visible until acknowledged. Android may delay reminders if LifeOS is force-stopped or its notification-listener service is disabled.", color = FMuted, fontSize = 11.sp)
        }

        FeatureCard("Island timer", "Start a simple elapsed timer and keep it visible on the Island") {
            val startedAt = prefs.getLong("lifeos_timer_started_at", 0L)
            val elapsed = if (timerRunning && startedAt > 0L) ((System.currentTimeMillis() - startedAt).coerceAtLeast(0L) / 1000L) else 0L
            Text(if (timerRunning) String.format(java.util.Locale.US, "Running · %02d:%02d elapsed", elapsed / 60L, elapsed % 60L) else "Timer stopped", color = FInk, fontSize = 14.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FButton(if (timerRunning) "Stop timer" else "Start timer") {
                    timerRunning = !timerRunning
                    prefs.edit().putBoolean("lifeos_timer_running", timerRunning).putLong("lifeos_timer_started_at", if (timerRunning) System.currentTimeMillis() else 0L).apply()
                    c.sendBroadcast(Intent("com.lifeos.TIMER_CHANGED").setPackage(c.packageName)); refresh++
                }
                TextButton(onClick = { timerRunning = false; prefs.edit().putBoolean("lifeos_timer_running", false).putLong("lifeos_timer_started_at", 0L).apply(); c.sendBroadcast(Intent("com.lifeos.TIMER_CHANGED").setPackage(c.packageName)); refresh++ }) { Text("Reset") }
            }
            Text("The Island displays elapsed time while this timer is running. It is independent of the Android Clock app timer.", color = FMuted, fontSize = 11.sp)
        }

        FeatureCard("Notification snooze", "Choose the default return interval for snoozed alerts") {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { listOf(5, 15, 30, 60, 240).forEach { m -> FilterChip(selected = snooze == m, onClick = { snooze = m; prefs.edit().putInt("snooze_minutes", m).apply() }, label = { Text(if (m == 240) "4h" else "${m}m") }) } }
            Text("Default snooze: ${if (snooze == 240) "4 hours" else "$snooze minutes"}. Snoozing dismisses the current system alert and brings it back inside the Island after this interval while the listener service remains active.", color = FMuted, fontSize = 11.sp)
        }

        FeatureCard("Island-only notifications", "Route visual notification alerts through LifeOS") {
            val notificationManager = remember { c.getSystemService(NotificationManager::class.java) }
            FSwitch("Suppress other notification pop-ups", islandOnly) { enabled ->
                if (enabled) {
                    if (!notificationManager.isNotificationPolicyAccessGranted) {
                        islandOnlyMessage = "Grant Do Not Disturb access, return here, then enable this switch."
                        runCatching { c.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    } else {
                        runCatching {
                            if (!prefs.getBoolean("island_only_mode", false)) {
                                prefs.edit().putInt("island_only_previous_filter", notificationManager.currentInterruptionFilter).apply()
                            }
                            notificationManager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_NONE)
                            prefs.edit().putBoolean("island_only_mode", true).apply()
                            islandOnly = true
                            islandOnlyMessage = "Island-only mode is active. Notifications remain in the shade; sound and vibration are also silenced by Android Do Not Disturb."
                        }.onFailure { islandOnlyMessage = "Could not enable Island-only mode: ${it.message}" }
                    }
                } else {
                    runCatching {
                        if (notificationManager.isNotificationPolicyAccessGranted) {
                            val previous = prefs.getInt("island_only_previous_filter", NotificationManager.INTERRUPTION_FILTER_ALL)
                            notificationManager.setInterruptionFilter(previous)
                        }
                        prefs.edit().putBoolean("island_only_mode", false).apply()
                        islandOnly = false
                        islandOnlyMessage = "Island-only mode is off. Android notification pop-ups follow your normal settings."
                    }.onFailure { islandOnlyMessage = "Could not restore notification settings: ${it.message}" }
                }
            }
            if (!notificationManager.isNotificationPolicyAccessGranted) {
                FButton("Grant Do Not Disturb access") {
                    runCatching { c.startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
            Text(islandOnlyMessage, color = if (islandOnly) FGreen else FMuted, fontSize = 11.sp)
            Text("Android does not expose a separate switch for hiding every app's heads-up banner. This mode uses Do Not Disturb to suppress visual interruptions; it may also silence notification sounds and vibration. Notifications are not deleted and remain available in the notification shade. Emergency and system-level alerts may still appear.", color = FMuted, fontSize = 11.sp)
        }

        FeatureCard("Island priority & app rules", "Control which apps can interrupt the Island") {
            OutlinedTextField(packageName, { packageName = it }, Modifier.fillMaxWidth(), label = { Text("App package name") }, singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { listOf("full", "compact", "blocked").forEach { v -> FilterChip(selected = appRule == v, onClick = { appRule = v }, label = { Text(v.replaceFirstChar { it.uppercase() }) }) } }
            Text("Notification priority", color = FMuted, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { listOf("high", "normal", "low").forEach { v -> FilterChip(selected = appPriority == v, onClick = { appPriority = v }, label = { Text(v.replaceFirstChar { it.uppercase() }) }) } }
            FButton("Save app rule") { if (packageName.contains('.')) { val pkg = packageName.trim(); c.getSharedPreferences("island_rules", Context.MODE_PRIVATE).edit().putString(pkg, appRule).apply(); c.getSharedPreferences("island_priority", Context.MODE_PRIVATE).edit().putString(pkg, appPriority).apply(); packageName = ""; refresh++ } }
            Text("Saved rules: ${rules.size}. Full = expanded alert · Compact = minimal alert · Blocked = ignore.", color = FMuted, fontSize = 11.sp)
            Text("Priority order: calls → navigation → timers → high-priority apps → normal → low → media → other alerts. Per-app priority is applied when choosing the active notification.", color = FBlue, fontSize = 12.sp)
        }

        FeatureCard("Earbuds & charging", "Live status from Android device signals") {
            Text(if (earbuds.isNotEmpty()) "●  ${earbuds.size} Bluetooth audio device(s) connected" else "○  No supported Bluetooth audio device detected", color = if (earbuds.isNotEmpty()) FGreen else FMuted, fontSize = 13.sp)
            Text("Battery: ${if (percent >= 0) "$percent%" else "Unavailable"} · ${if (plugged) "Charging" else "On battery"}", color = FInk, fontSize = 13.sp)
            Text("Charging animation is shown by the Island while plugged in. Earbud battery percentages depend on the headset and Android Bluetooth profile; connection status is available here.", color = FMuted, fontSize = 11.sp)
        }

        FeatureCard("Subscriptions", "Track recurring costs and renewal cycles") {
            OutlinedTextField(subName, { subName = it }, Modifier.fillMaxWidth(), label = { Text("Service name") }, singleLine = true)
            OutlinedTextField(subCost, { subCost = it }, Modifier.fillMaxWidth(), label = { Text("Amount (₹)") }, singleLine = true)
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) { listOf("Monthly", "Yearly", "Weekly").forEach { FilterChip(selected = subCycle == it, onClick = { subCycle = it }, label = { Text(it) }) } }
            FButton("Add subscription") { val cost = subCost.toDoubleOrNull(); if (subName.isNotBlank() && cost != null && cost >= 0) { val a = readArray(c, "subscriptions"); a.put(JSONObject().put("name", subName.trim()).put("amount", cost).put("cycle", subCycle)); writeArray(c, "subscriptions", a); subName = ""; subCost = ""; refresh++ } }
            for (i in 0 until subscriptions.length()) { val o = subscriptions.optJSONObject(i) ?: continue; Text("${o.optString("name")}  ·  ₹${o.optString("amount")} / ${o.optString("cycle")}", color = FInk, fontSize = 12.sp) }
        }

        FeatureCard("Habit streaks", "A lightweight daily check-in") {
            var habitName by remember { mutableStateOf("") }
            OutlinedTextField(habitName, { habitName = it }, Modifier.fillMaxWidth(), label = { Text("Habit name") }, singleLine = true)
            FButton("Check in today") { if (habitName.isNotBlank()) { val a = readArray(c, "habit_entries"); a.put(JSONObject().put("name", habitName.trim()).put("day", LocalDate.now().toString())); writeArray(c, "habit_entries", a); habitName = ""; refresh++ } }
            val count = (0 until habits.length()).count { habits.optJSONObject(it)?.optString("day") == LocalDate.now().toString() }
            Text("$count check-in(s) today · ${habits.length()} total records", color = FGreen, fontSize = 12.sp)
        }

        FeatureCard("Travel mode", "A simplified travel-ready profile") {
            FSwitch("Enable travel mode", travel) { travel = it; prefs.edit().putBoolean("travel_mode", it).apply() }
            Text("Use this profile for trip notes, tickets and travel alerts. It does not automatically change system connectivity settings.", color = FMuted, fontSize = 11.sp)
        }

        FeatureCard("Gaming mode", "Reduce interruptions while playing") {
            FSwitch("Hide / pause Island updates", gaming) { gaming = it; prefs.edit().putBoolean("gaming_mode", it).apply(); c.sendBroadcast(Intent("com.lifeos.GAMING_MODE_CHANGED").setPackage(c.packageName).putExtra("enabled", it)) }
            Text("Manual toggle for now. Automatic game detection requires Usage Access permission and should be opt-in.", color = FMuted, fontSize = 11.sp)
        }

        FeatureCard("Focus mode", "Full-screen focus takeover with a manual exit") {
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf(15, 25, 45, 60, 90).forEach { m -> FilterChip(selected = focusMinutes == m, onClick = { focusMinutes = m; prefs.edit().putInt("focus_minutes", m).apply() }, label = { Text("${m}m") }) }
            }
            FSwitch("Start focus takeover", focusActive) { active -> focusActive = active; prefs.edit().putBoolean("focus_active", active).apply(); c.sendBroadcast(Intent("com.lifeos.FOCUS_MODE_CHANGED").setPackage(c.packageName).putExtra("enabled", active).putExtra("minutes", focusMinutes)) }
            Text("The full-screen takeover ends when the selected duration expires, or earlier if you press END FOCUS. It requires the overlay permission and active Island listener.", color = FMuted, fontSize = 11.sp)
        }

        FeatureCard("Time capsule", "Write something to unlock on a date you choose") {
            OutlinedTextField(capsuleText, { capsuleText = it }, Modifier.fillMaxWidth(), label = { Text("Message for your future self") }, minLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Open on ${capsuleDate.format(DateTimeFormatter.ofPattern("d MMM yyyy"))}", Modifier.weight(1f), color = FInk, fontSize = 12.sp)
                TextButton(onClick = { DatePickerDialog(c, { _, y, m, d -> capsuleDate = LocalDate.of(y, m + 1, d) }, capsuleDate.year, capsuleDate.monthValue - 1, capsuleDate.dayOfMonth).show() }) { Text("Choose date") }
            }
            FButton("Seal time capsule") { if (capsuleText.isNotBlank()) { val a = readArray(c, "capsules"); a.put(JSONObject().put("text", capsuleText.trim()).put("date", capsuleDate.toString())); writeArray(c, "capsules", a); capsuleText = ""; refresh++ } }
            for (i in 0 until capsules.length()) { val o = capsules.optJSONObject(i) ?: continue; val date = runCatching { LocalDate.parse(o.optString("date")) }.getOrNull(); val ready = date != null && !date.isAfter(LocalDate.now()); Text(if (ready) "${o.optString("date")} · ${o.optString("text")}" else "🔒  Sealed until ${o.optString("date")}", color = if (ready) FGreen else FMuted, fontSize = 11.sp) }
        }

        FeatureCard("Password manager", "Encrypted local vault · never store plain-text passwords") {
            OutlinedTextField(vaultSite, { vaultSite = it }, Modifier.fillMaxWidth(), label = { Text("Website / service") }, singleLine = true)
            OutlinedTextField(vaultUser, { vaultUser = it }, Modifier.fillMaxWidth(), label = { Text("Username / email") }, singleLine = true)
            OutlinedTextField(vaultPass, { vaultPass = it }, Modifier.fillMaxWidth(), label = { Text("Password") }, singleLine = true)
            FButton("Save encrypted entry") { if (vaultSite.isNotBlank() && vaultPass.isNotBlank()) { runCatching { val encrypted = PasswordCrypto.encrypt(c, vaultPass); val a = readArray(c, "password_entries"); a.put(JSONObject().put("site", vaultSite.trim()).put("user", vaultUser.trim()).put("secret", encrypted)); writeArray(c, "password_entries", a); vaultSite = ""; vaultUser = ""; vaultPass = ""; vaultMessage = "Encrypted entry saved"; refresh++ }.onFailure { vaultMessage = "Could not encrypt entry: ${it.message}" } } }
            Text(vaultMessage, color = FGreen, fontSize = 11.sp)
            for (i in 0 until vault.length()) {
                val o = vault.optJSONObject(i) ?: continue
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("🔒  ${o.optString("site")}", color = FInk, fontSize = 12.sp); Text(o.optString("user"), color = FMuted, fontSize = 10.sp) }
                    TextButton(onClick = {
                        val km = c.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
                        val confirm = km.createConfirmDeviceCredentialIntent("Unlock password", "Authenticate to reveal this saved password")
                        if (confirm == null) vaultMessage = "Set a secure screen lock to reveal passwords" else { pendingSecret = o.optString("secret"); revealedSite = o.optString("site"); unlockLauncher.launch(confirm) }
                    }) { Text("Reveal", color = FBlue) }
                }
                if (revealedSite == o.optString("site") && revealedPassword.isNotBlank()) Text("Password: $revealedPassword", color = FGreen, fontSize = 12.sp)
            }
            Text("Entries are encrypted with an Android Keystore AES-GCM key. Password reveal requires device credential authentication. Vault entries are device-bound and are not synced.", color = FMuted, fontSize = 11.sp)
        }

        FeatureCard("Device sync", "Prepare for encrypted multi-device sync") {
            OutlinedTextField(syncEndpoint, { syncEndpoint = it }, Modifier.fillMaxWidth(), label = { Text("Your sync server URL (optional)") }, singleLine = true)
            FButton("Save sync endpoint") { prefs.edit().putString("sync_endpoint", syncEndpoint.trim()).apply(); syncInfo = if (syncEndpoint.startsWith("https://")) "Endpoint saved. Sync protocol and server authentication still need configuration." else "Use an HTTPS endpoint to protect transport." }
            Text(syncInfo, color = FMuted, fontSize = 11.sp)
            Text("No data is uploaded yet. Password entries must be encrypted client-side before any sync provider is connected.", color = FBlue, fontSize = 11.sp)
        }
    }
}

@Composable private fun FeatureCard(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(color = FCard, shape = RoundedCornerShape(22.dp), border = androidx.compose.foundation.BorderStroke(1.dp, FEdge), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, color = FInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = FMuted, fontSize = 11.sp)
            content()
        }
    }
}

@Composable private fun FButton(label: String, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(13.dp), colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE9EAEC), contentColor = Color(0xFF111216))) { Text(label, fontWeight = FontWeight.SemiBold) }
}

@Composable private fun FSwitch(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { Text(label, Modifier.weight(1f), color = FInk, fontSize = 13.sp); Switch(checked, onCheckedChange = onChecked) }
}

object PasswordCrypto {
    private const val ALIAS = "lifeos_password_vault_key"
    private fun key(): java.security.Key {
        val ks = java.security.KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = ks.getKey(ALIAS, null)
        if (existing != null) return existing
        val generator = javax.crypto.KeyGenerator.getInstance(android.security.keystore.KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        val spec = android.security.keystore.KeyGenParameterSpec.Builder(ALIAS, android.security.keystore.KeyProperties.PURPOSE_ENCRYPT or android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build()
        generator.init(spec)
        return generator.generateKey()
    }
    fun encrypt(context: Context, plain: String): String {
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.ENCRYPT_MODE, key())
        val iv = cipher.iv
        val encrypted = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return android.util.Base64.encodeToString(iv + encrypted, android.util.Base64.NO_WRAP)
    }
    fun decrypt(context: Context, encoded: String): String {
        val bytes = android.util.Base64.decode(encoded, android.util.Base64.NO_WRAP)
        require(bytes.size > 12) { "Invalid encrypted entry" }
        val iv = bytes.copyOfRange(0, 12)
        val payload = bytes.copyOfRange(12, bytes.size)
        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(javax.crypto.Cipher.DECRYPT_MODE, key(), javax.crypto.spec.GCMParameterSpec(128, iv))
        return String(cipher.doFinal(payload), Charsets.UTF_8)
    }
}
