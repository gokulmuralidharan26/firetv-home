package com.clauded.firehome

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/** Grid of every installed app. */
class AllAppsActivity : Activity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val u = ui(this)
        val grid = GridLayout(this).apply { columnCount = 5; setPadding(u.dp(56), u.dp(24), u.dp(56), u.dp(56)); clipChildren = false }
        for (app in AppCatalog.allApps(this)) {
            val t = u.tile(app.label, app.color, app.banner, widthDp = 150) { AppCatalog.launch(this, app.pkg) }
            grid.addView(t, GridLayout.LayoutParams().apply {
                width = t.layoutParams.width; height = t.layoutParams.height; setMargins(u.dp(10), u.dp(10), u.dp(10), u.dp(10))
            })
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(0xFF0E1220.toInt()); clipChildren = false
            addView(LinearLayout(this@AllAppsActivity).apply {
                orientation = LinearLayout.VERTICAL; clipChildren = false
                addView(u.text("All apps", 30f, Color.WHITE, light = true).apply { setPadding(u.dp(56), u.dp(36), 0, 0) })
                addView(grid)
            })
        })
        grid.getChildAt(0)?.requestFocus()
    }
}

/** One-button setup: home-button takeover, debloat, screensaver, speed tweaks. */
class SetupActivity : Activity() {
    private lateinit var log: TextView
    private lateinit var scroll: ScrollView

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val u = ui(this)
        log = u.text("", 16f, 0xDDFFFFFF.toInt()).apply { setLineSpacing(0f, 1.25f) }
        scroll = ScrollView(this).apply { addView(log) }

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; clipChildren = false }
        fun btn(label: String, color: Int, action: () -> Unit) = u.tile(label, color, null, widthDp = 190, onClick = action).also {
            buttons.addView(it, LinearLayout.LayoutParams(it.layoutParams.width, it.layoutParams.height).apply { rightMargin = u.dp(20) })
        }
        btn("Run tune-up", 0xFF1F7A5C.toInt()) { runAsync { Tuneup.run(this, ::append) } }
        btn("Test connection", 0xFF2A3350.toInt()) {
            runAsync { append(if (SelfAdb.isWorking()) "✓ ADB works — remote & tune-up are ready." else "✗ ADB not reachable. See steps above.") }
        }
        btn("Undo everything", 0xFF6B2B2B.toInt()) { runAsync { Tuneup.restoreAll(::append) } }

        val idleRow = u.text("Wallpaper starts after ${Prefs.idleMinutes(this)} min idle  (change it from the phone remote)", 15f, 0xAAFFFFFF.toInt())

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setBackgroundColor(0xFF0E1220.toInt())
            setPadding(u.dp(56), u.dp(40), u.dp(56), u.dp(32)); clipChildren = false
            addView(u.text("Setup & tune-up", 34f, Color.WHITE, light = true))
            addView(u.text(
                "Before running: Settings › My Fire TV › Developer Options › turn ON “ADB Debugging”.\n" +
                "(No Developer Options? Settings › My Fire TV › About › click your TV's name 7 times.)\n" +
                "When the TV asks “Allow USB debugging?”, tick “Always allow” and press OK.",
                16f, 0xCCFFFFFF.toInt()).apply { setPadding(0, u.dp(12), 0, u.dp(20)) })
            addView(buttons, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = u.dp(16) })
            addView(idleRow)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = u.dp(16) })
        })
        buttons.getChildAt(0).requestFocus()
    }

    private fun runAsync(block: () -> Unit) = Net.io.execute {
        try { block() } catch (e: Exception) { append("✗ ${e.message}") }
    }

    private fun append(line: String) = runOnUiThread {
        log.append(line + "\n"); scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }
}
