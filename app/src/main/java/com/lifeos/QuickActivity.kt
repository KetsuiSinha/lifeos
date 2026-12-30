package com.lifeos

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.text.InputType
import android.widget.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/** Small popup over the home screen for actions a widget can't do itself (typing, reading the clipboard). */
class QuickActivity : Activity() {
    private val scope = MainScope()
    private var kind = "Task"
    private var saved = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        kind = intent.getStringExtra("kind") ?: "Task"
        if (kind == "Clip") return
        val money = kind == "Expense" || kind == "Income"
        val face = resources.getFont(R.font.urbanist_semi)
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(48, 48, 48, 48); setBackgroundColor(getColor(R.color.top)) }
        box.addView(TextView(this).apply { text = "Add ${kind.lowercase()}"; textSize = 20f; typeface = face; setTextColor(getColor(R.color.ink)) })
        val input = EditText(this).apply {
            hint = if (money) "Amount (₹)" else "Title"
            setTextColor(getColor(R.color.ink)); setHintTextColor(getColor(R.color.sub))
            inputType = if (money) InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }
        box.addView(input)
        fun spinner(values: List<String>) = Spinner(this).also {
            it.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, values); box.addView(it)
        }
        val account = if (money) spinner(emptyList()) else null
        val category = if (kind == "Expense") spinner(listOf("Food", "Transport", "Shopping", "Bills", "Health", "Education", "Other")) else null
        var accounts = emptyList<Account>()
        if (money) scope.launch {
            accounts = Db.dao(this@QuickActivity).accounts().first()
            account?.adapter = ArrayAdapter(this@QuickActivity, android.R.layout.simple_spinner_dropdown_item, accounts.map { it.name }.ifEmpty { listOf("Cash (new)") })
        }
        box.addView(Button(this).apply {
            text = "Save"; isAllCaps = false; typeface = face; setTextColor(getColor(R.color.dark)); setBackgroundResource(R.drawable.button)
            setOnClickListener {
                val value = input.text.toString().trim()
                val paise = value.toBigDecimalOrNull()?.movePointRight(2)?.toLong() ?: 0L
                if (value.isEmpty() || (money && paise <= 0)) { input.error = if (money) "Enter an amount" else "Enter a title"; return@setOnClickListener }
                isEnabled = false
                scope.launch {
                    val dao = Db.dao(this@QuickActivity)
                    if (money) {
                        if (dao.accounts().first().isEmpty()) dao.add(Account(name = "Cash", opening = 0))
                        val all = dao.accounts().first()
                        val id = accounts.getOrNull(account?.selectedItemPosition ?: 0)?.id ?: all.first().id
                        dao.add(Txn(accountId = id, paise = if (kind == "Expense") -paise else paise, category = category?.selectedItem?.toString() ?: "Income", day = today()))
                    } else dao.add(Item(kind = kind, title = value, pinned = true))
                    done("$kind saved")
                }
            }
        })
        setContentView(box)
        window.setLayout((resources.displayMetrics.widthPixels * 0.9).toInt(), LinearLayout.LayoutParams.WRAP_CONTENT)
    }

    // Android only allows clipboard reads once the window has focus.
    override fun onWindowFocusChanged(focus: Boolean) {
        super.onWindowFocusChanged(focus)
        if (!focus || kind != "Clip" || saved) return
        saved = true
        val text = getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
        if (text.isBlank()) return done("Clipboard is empty")
        val p = getSharedPreferences("lifeos_features", Context.MODE_PRIVATE)
        val a = runCatching { org.json.JSONArray(p.getString("clipboard_vault", "[]")) }.getOrElse { org.json.JSONArray() }
        a.put(org.json.JSONObject().put("text", text).put("time", System.currentTimeMillis()))
        while (a.length() > 50) a.remove(0)
        p.edit().putString("clipboard_vault", a.toString()).apply()
        done("Clip saved")
    }

    private fun done(message: String) {
        refreshWidgets(this); Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); finish()
    }
    override fun onDestroy() { scope.cancel(); super.onDestroy() }
}
