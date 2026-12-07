package com.clauded.firehome

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.format.DateFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Date

class MainActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var u: ui
    private lateinit var bg: ImageView
    private lateinit var clock: TextView
    private lateinit var date: TextView
    private lateinit var weather: TextView
    private lateinit var nowPlaying: TextView
    private lateinit var row: LinearLayout
    private lateinit var qrImage: ImageView
    private lateinit var qrText: TextView
    private var lastUrl = ""

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        u = ui(this)
        SelfAdb.init(this)
        RemoteService.start(this)
        setContentView(build())
    }

    private fun build(): View {
        val root = FrameLayout(this)
        bg = ImageView(this).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = 0f }
        root.addView(bg, FrameLayout.LayoutParams(-1, -1))
        root.addView(View(this).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(0x99000000.toInt(), 0x55000000, 0xEE000000.toInt()))
        }, FrameLayout.LayoutParams(-1, -1))

        // ── Top-left: clock & date ───────────────────────────────
        clock = u.text("", 84f, Color.WHITE, light = true)
        date = u.text("", 22f, 0xDDFFFFFF.toInt())
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; addView(clock); addView(date)
        }, FrameLayout.LayoutParams(-2, -2).apply { setMargins(u.dp(56), u.dp(36), 0, 0) })

        // ── Top-right: weather ───────────────────────────────────
        weather = u.text("", 22f, Color.WHITE).apply { gravity = Gravity.END }
        root.addView(weather, FrameLayout.LayoutParams(-2, -2, Gravity.END).apply { setMargins(0, u.dp(48), u.dp(56), 0) })

        // ── Middle: now playing ──────────────────────────────────
        nowPlaying = u.text("", 18f, Color.WHITE).apply {
            background = u.rounded(0x66000000, 24); setPadding(u.dp(18), u.dp(8), u.dp(18), u.dp(8)); visibility = View.GONE
        }
        root.addView(nowPlaying, FrameLayout.LayoutParams(-2, -2).apply { setMargins(u.dp(56), u.dp(190), 0, 0) })

        // ── Bottom: app row ──────────────────────────────────────
        row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(u.dp(56), u.dp(24), u.dp(56), u.dp(24)); clipChildren = false; clipToPadding = false
        }
        val scroller = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false; clipChildren = false; clipToPadding = false; addView(row)
        }
        val bottom = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; clipChildren = false
            addView(u.text("Your apps", 18f, 0xCCFFFFFF.toInt(), bold = true).apply { setPadding(u.dp(56), 0, 0, 0) })
            addView(scroller)
        }
        root.addView(bottom, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM).apply { bottomMargin = u.dp(36) })

        // ── Top-right under weather: phone remote QR ─────────────
        qrImage = ImageView(this)
        qrText = u.text("", 13f, 0xCCFFFFFF.toInt()).apply { gravity = Gravity.CENTER }
        root.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = u.rounded(0x55000000, 16); setPadding(u.dp(12), u.dp(12), u.dp(12), u.dp(10))
            addView(qrImage, LinearLayout.LayoutParams(u.dp(96), u.dp(96)))
            addView(u.text("Phone remote", 13f, Color.WHITE, bold = true).apply { setPadding(0, u.dp(6), 0, 0) })
            addView(qrText)
        }, FrameLayout.LayoutParams(-2, -2, Gravity.END).apply { setMargins(0, u.dp(96), u.dp(56), 0) })
        return root
    }

    private fun fillRow() {
        row.removeAllViews()
        val gap = u.dp(18)
        fun add(v: View) = row.addView(v, LinearLayout.LayoutParams(v.layoutParams.width, v.layoutParams.height).apply { rightMargin = gap })
        for (app in AppCatalog.resolveFavorites(this)) add(u.tile(app.label, app.color, app.banner) { AppCatalog.launch(this, app.pkg) })
        add(u.tile("All apps", 0xFF2A3350.toInt(), null) { startActivity(Intent(this, AllAppsActivity::class.java)) })
        add(u.tile("Wallpaper", 0xFF3B2A50.toInt(), null) { startScreensaver() })
        add(u.tile("Settings", 0xFF33363D.toInt(), null) {
            Prefs.allowAmazonHomeFor(this, 60_000)
            startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })
        add(u.tile("Setup & tune-up", 0xFF1F4D45.toInt(), null) { startActivity(Intent(this, SetupActivity::class.java)) })
        row.getChildAt(0)?.requestFocus()
    }

    // ── Idle → wallpaper ─────────────────────────────────────────
    private val idle = Runnable { startScreensaver() }
    private fun resetIdle() { h.removeCallbacks(idle); h.postDelayed(idle, Prefs.idleMinutes(this) * 60_000L) }
    private fun startScreensaver() = startActivity(Intent(this, ScreensaverActivity::class.java))

    override fun dispatchKeyEvent(e: KeyEvent): Boolean { resetIdle(); return super.dispatchKeyEvent(e) }

    // Back on the home screen does nothing (prevents dropping into Amazon's launcher).
    @Deprecated("Deprecated in Java") override fun onBackPressed() {}

    private val tick = object : Runnable {
        override fun run() {
            val now = Date()
            clock.text = DateFormat.getTimeFormat(this@MainActivity).format(now)
            date.text = DateFormat.format("EEEE, MMMM d", now)
            Weather.latest?.let { weather.text = "${it.icon}  ${it.temp}°   H ${it.hi}°  L ${it.lo}°\n${Prefs.city(this@MainActivity)}" }
            val np = NowPlaying.current(this@MainActivity)
            nowPlaying.visibility = if (np == null) View.GONE else View.VISIBLE
            if (np != null) nowPlaying.text = "${if (np.playing) "▶" else "❚❚"}  ${np.title}" +
                    (if (np.artist.isNotEmpty()) "  ·  ${np.artist}" else "") + "   — ${np.app}"
            val url = remoteUrl()
            if (url != lastUrl) { lastUrl = url; qrImage.setImageBitmap(qr(url)); qrText.text = url.removePrefix("http://") }
            h.postDelayed(this, 1000)
        }
    }

    override fun onResume() {
        super.onResume()
        fillRow(); h.post(tick); resetIdle()
        Net.io.execute {
            Weather.refresh(this)
            val list = Wallpapers.list()
            val bmp = list.firstOrNull()?.let { Net.bitmap(this, it.first) }
            if (bmp != null) h.post { bg.setImageBitmap(bmp); bg.animate().alpha(1f).setDuration(800).start() }
        }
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
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, 256, 256, mapOf(com.google.zxing.EncodeHintType.MARGIN to 1))
        val px = IntArray(256 * 256) { if (m[it % 256, it / 256]) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(px, 256, 256, Bitmap.Config.RGB_565)
    }
}
