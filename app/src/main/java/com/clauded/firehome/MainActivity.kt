package com.clauded.firehome

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Calendar
import java.util.Date

/**
 * The home screen, laid out like a modern streaming-box home:
 *  - the top of the screen is a big photo "shelf" with the time, date and weather,
 *  - a row of your main apps sits along its bottom edge,
 *  - press Down for every other app on a blurred, dimmed background.
 */
class MainActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var u: ui
    private lateinit var bgA: ImageView
    private lateinit var bgB: ImageView
    private lateinit var shade: View
    private lateinit var shelfInfo: View
    private lateinit var clock: TextView
    private lateinit var greeting: TextView
    private lateinit var date: TextView
    private lateinit var weather: TextView
    private lateinit var nowPlaying: TextView
    private lateinit var scroll: ScrollView
    private lateinit var dock: LinearLayout
    private lateinit var grid: GridLayout
    private lateinit var overlay: FrameLayout
    private lateinit var qrImage: ImageView
    private lateinit var qrText: TextView
    private var frontBg: ImageView? = null
    private var wpIndex = 0
    private var lastUrl = ""
    private var inGrid = false

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        u = ui(this)
        SelfAdb.init(this)
        RemoteService.start(this)
        setContentView(build())
    }

    private fun build(): View {
        val root = FrameLayout(this).apply { setBackgroundColor(Color.BLACK) }

        // ── Background photo (two layers so it can crossfade) ──────────
        bgA = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = 0f }
        bgB = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = 0f }
        root.addView(bgA, FrameLayout.LayoutParams(-1, -1)); root.addView(bgB, FrameLayout.LayoutParams(-1, -1))
        // Soft vignette: darker at the top corner (for the clock) and the bottom (for the apps)
        root.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x88000000.toInt(), 0x00000000, 0x00000000, 0xCC000000.toInt()))
        }, FrameLayout.LayoutParams(-1, -1))
        // Extra dimming that fades in when you scroll down to all apps
        shade = View(this).apply { setBackgroundColor(0xB3000000.toInt()); alpha = 0f }
        root.addView(shade, FrameLayout.LayoutParams(-1, -1))

        // ── Shelf info: greeting, big clock, date, weather ──────────
        greeting = u.text("", 20f, 0xE6FFFFFF.toInt(), bold = true)
        clock = u.text("", 96f, Color.WHITE, light = true).apply { includeFontPadding = false; letterSpacing = -0.02f }
        date = u.text("", 22f, 0xE6FFFFFF.toInt())
        weather = u.text("", 20f, 0xE6FFFFFF.toInt()).apply { setPadding(0, u.dp(6), 0, 0) }
        nowPlaying = u.text("", 16f, Color.WHITE, shadow = false).apply {
            background = glass(22); setPadding(u.dp(18), u.dp(9), u.dp(20), u.dp(9)); visibility = View.GONE
        }
        shelfInfo = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(greeting); addView(clock); addView(date); addView(weather)
            addView(nowPlaying, LinearLayout.LayoutParams(-2, -2).apply { topMargin = u.dp(18) })
        }
        root.addView(shelfInfo, FrameLayout.LayoutParams(-2, -2).apply { setMargins(u.dp(64), u.dp(44), 0, 0) })

        // ── Scrolling content: spacer, dock row, all-apps grid ──────
        dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; clipChildren = false; clipToPadding = false
            setPadding(u.dp(52), u.dp(28), u.dp(52), u.dp(8))
        }
        val dockScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; clipChildren = false; clipToPadding = false; addView(dock)
        }
        grid = GridLayout(this).apply {
            columnCount = 5; clipChildren = false; clipToPadding = false
            setPadding(u.dp(50), u.dp(8), u.dp(40), u.dp(80))
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false
            addView(View(this@MainActivity), LinearLayout.LayoutParams(-1, u.dp(318)))
            addView(dockScroll)
            addView(u.text("All Apps", 22f, Color.WHITE, bold = true).apply { setPadding(u.dp(64), u.dp(40), 0, u.dp(8)) })
            addView(grid)
        }
        scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false; clipChildren = false; clipToPadding = false
            isSmoothScrollingEnabled = true; addView(content)
        }
        root.addView(scroll, FrameLayout.LayoutParams(-1, -1))

        // ── Phone-remote panel (opens from its tile) ────────────────
        qrImage = ImageView(this)
        qrText = u.text("", 18f, Color.WHITE, shadow = false).apply { gravity = Gravity.CENTER }
        overlay = FrameLayout(this).apply {
            setBackgroundColor(0xCC000000.toInt()); visibility = View.GONE; isClickable = true
            addView(LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                background = glass(28); setPadding(u.dp(44), u.dp(36), u.dp(44), u.dp(32))
                addView(u.text("Phone Remote", 30f, Color.WHITE, bold = true, shadow = false))
                addView(u.text("Point your phone's camera at the code", 17f, 0xCCFFFFFF.toInt(), shadow = false)
                    .apply { setPadding(0, u.dp(6), 0, u.dp(22)) })
                addView(qrImage, LinearLayout.LayoutParams(u.dp(220), u.dp(220)))
                addView(qrText, LinearLayout.LayoutParams(-2, -2).apply { topMargin = u.dp(16) })
                addView(u.text("Press Back to close", 14f, 0x99FFFFFF.toInt(), shadow = false).apply { setPadding(0, u.dp(14), 0, 0) })
            }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
        root.addView(overlay, FrameLayout.LayoutParams(-1, -1))

        // Blur & dim the photo when focus moves into the all-apps grid
        root.viewTreeObserver.addOnGlobalFocusChangeListener { _, now ->
            if (now != null) setGridMode(isInside(now, grid))
        }
        return root
    }

    private fun glass(radiusDp: Int) = GradientDrawable().apply {
        setColor(0x59FFFFFF); cornerRadius = u.dp(radiusDp).toFloat(); setStroke(u.dp(1), 0x33FFFFFF)
    }

    private fun isInside(v: View, parent: ViewGroup): Boolean {
        var p = v.parent
        while (p != null) { if (p === parent) return true; p = p.parent }
        return false
    }

    private fun setGridMode(on: Boolean) {
        if (on == inGrid) return
        inGrid = on
        shade.animate().alpha(if (on) 1f else 0f).setDuration(300).start()
        shelfInfo.animate().alpha(if (on) 0f else 1f).setDuration(250).start()
        if (Build.VERSION.SDK_INT >= 31) {
            val fx = if (on) RenderEffect.createBlurEffect(60f, 60f, Shader.TileMode.CLAMP) else null
            bgA.setRenderEffect(fx); bgB.setRenderEffect(fx)
        }
        if (!on) scroll.smoothScrollTo(0, 0)
    }

    private fun fillApps() {
        dock.removeAllViews(); grid.removeAllViews()
        val favs = AppCatalog.resolveFavorites(this)
        for (app in favs) {
            dock.addView(u.appIcon(app.label, app.color, app.banner, widthDp = 196) { AppCatalog.launch(this, app.pkg) })
        }
        val favPkgs = favs.map { it.pkg }.toSet()
        fun addToGrid(v: View) = grid.addView(v, GridLayout.LayoutParams().apply {
            width = v.layoutParams.width; height = ViewGroup.LayoutParams.WRAP_CONTENT
            setMargins(u.dp(6), u.dp(10), u.dp(6), u.dp(6))
        })
        // Built-in tiles first, then every other installed app
        addToGrid(u.appIcon("Phone Remote", 0xFF2C3E66.toInt(), null, 140, glyph = "📱", alwaysShowName = true) { showRemotePanel() })
        addToGrid(u.appIcon("Screensaver", 0xFF3D2C66.toInt(), null, 140, glyph = "🌄", alwaysShowName = true) { startScreensaver() })
        addToGrid(u.appIcon("Settings", 0xFF3A3D45.toInt(), null, 140, glyph = "⚙️", alwaysShowName = true) {
            Prefs.allowAmazonHomeFor(this, 60_000)
            startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        addToGrid(u.appIcon("Setup & Tune-up", 0xFF1F4D45.toInt(), null, 140, glyph = "🛠️", alwaysShowName = true) {
            startActivity(Intent(this, SetupActivity::class.java))
        })
        for (app in AppCatalog.allApps(this).filter { it.pkg !in favPkgs })
            addToGrid(u.appIcon(app.label, app.color, app.banner, 140, alwaysShowName = true) { AppCatalog.launch(this, app.pkg) })

        (dock.getChildAt(0) as? ViewGroup)?.getChildAt(0)?.requestFocus()
    }

    private fun showRemotePanel() {
        overlay.alpha = 0f; overlay.visibility = View.VISIBLE
        overlay.animate().alpha(1f).setDuration(200).start()
    }

    // ── Idle → screensaver ──────────────────────────────────────
    private val idle = Runnable { startScreensaver() }
    private fun resetIdle() { h.removeCallbacks(idle); h.postDelayed(idle, Prefs.idleMinutes(this) * 60_000L) }
    private fun startScreensaver() = startActivity(Intent(this, ScreensaverActivity::class.java))

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        resetIdle()
        if (e.action == KeyEvent.ACTION_DOWN) LastMove.record(e.keyCode)
        if (overlay.visibility == View.VISIBLE) {
            if (e.action == KeyEvent.ACTION_UP && (e.keyCode == KeyEvent.KEYCODE_BACK || e.keyCode == KeyEvent.KEYCODE_DPAD_CENTER))
                overlay.animate().alpha(0f).setDuration(150).withEndAction { overlay.visibility = View.GONE }.start()
            return true
        }
        if (e.keyCode == KeyEvent.KEYCODE_BACK) {
            // Back from the app grid returns to the top row; on the top row it does nothing.
            if (e.action == KeyEvent.ACTION_UP && inGrid) (dock.getChildAt(0) as? ViewGroup)?.getChildAt(0)?.requestFocus()
            return true
        }
        return super.dispatchKeyEvent(e)
    }

    private val tick = object : Runnable {
        override fun run() {
            val now = Date()
            clock.text = DateFormat.getTimeFormat(this@MainActivity).format(now)
            date.text = DateFormat.format("EEEE, MMMM d", now)
            greeting.text = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
                in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; in 17..21 -> "Good evening"; else -> "Good night"
            }
            Weather.latest?.let { weather.text = "${it.icon}  ${it.temp}°  ${it.desc}   ·   H ${it.hi}°  L ${it.lo}°" }
            val np = NowPlaying.current(this@MainActivity)
            nowPlaying.visibility = if (np == null) View.GONE else View.VISIBLE
            if (np != null) nowPlaying.text = "${if (np.playing) "▶" else "❚❚"}   ${np.title}" +
                    (if (np.artist.isNotEmpty()) "  —  ${np.artist}" else "") + "   ·  ${np.app}"
            val url = remoteUrl()
            if (url != lastUrl) { lastUrl = url; qrImage.setImageBitmap(qr(url)); qrText.text = url.removePrefix("http://") }
            h.postDelayed(this, 1000)
        }
    }

    // New background photo every minute, crossfading
    private val rotateBg = object : Runnable {
        override fun run() { showNextBg(); h.postDelayed(this, 60_000) }
    }

    private fun showNextBg() = Net.io.execute {
        Weather.refresh(this)
        val list = Wallpapers.list(this, Prefs.bgSource(this))
        if (list.isEmpty()) return@execute
        val bmp = Net.bitmap(this, list[wpIndex++ % list.size].url) ?: return@execute
        h.post {
            val next = if (frontBg === bgA) bgB else bgA
            next.setImageBitmap(bmp); next.scaleX = 1.04f; next.scaleY = 1.04f
            next.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(1600).start()
            frontBg?.animate()?.alpha(0f)?.setDuration(1600)?.start()
            frontBg = next
        }
    }

    override fun onResume() {
        super.onResume()
        inGrid = true; setGridMode(false)
        fillApps(); h.post(tick); h.post(rotateBg); resetIdle()
    }

    override fun onPause() { super.onPause(); h.removeCallbacksAndMessages(null) }

    private fun remoteUrl(): String {
        val ip = try {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }.firstOrNull { it is Inet4Address }?.hostAddress
        } catch (e: Exception) { null } ?: "no-network"
        return "http://$ip:${RemoteService.PORT}"
    }

    private fun qr(text: String): Bitmap {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 256, 256, mapOf(EncodeHintType.MARGIN to 1))
        val px = IntArray(256 * 256) { if (m[it % 256, it / 256]) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(px, 256, 256, Bitmap.Config.RGB_565)
    }
}
