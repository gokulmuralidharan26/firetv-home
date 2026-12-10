package com.clauded.firehome

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import java.net.Inet4Address
import java.net.NetworkInterface

/** The phone remote's address on your Wi-Fi, and a QR code for it. */
object RemoteInfo {
    fun url(): String {
        val ip = try {
            NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }.firstOrNull { it is Inet4Address }?.hostAddress
        } catch (e: Exception) { null } ?: "no-network"
        return "http://$ip:${RemoteService.PORT}"
    }

    fun qr(text: String, size: Int = 512): Bitmap {
        val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, size, size, mapOf(EncodeHintType.MARGIN to 1))
        val px = IntArray(size * size) { if (m[it % size, it / size]) Color.BLACK else Color.WHITE }
        return Bitmap.createBitmap(px, size, size, Bitmap.Config.RGB_565)
    }
}

/** Every app. Hold OK on an app to hide it (undo from Setup). */
class AllAppsActivity : Activity() {
    private lateinit var view: AllAppsView
    private lateinit var remotePanel: FrameLayout
    private lateinit var sheet: ActionSheet

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        view = AllAppsView(this)
        sheet = ActionSheet(this)
        Backdrop.bitmap?.let { view.backdrop.show(it, animate = false) }
        view.addPill(PillButton(this, "Phone Remote") { showRemote() })
        view.addPill(PillButton(this, "Screensaver") { startActivity(Intent(this, ScreensaverActivity::class.java)) })
        view.addPill(PillButton(this, "Setup") { startActivity(Intent(this, SetupActivity::class.java)) })
        view.addPill(PillButton(this, "Appstore") { AppCatalog.openInStore(this) })
        view.addPill(PillButton(this, "Settings") {
            Prefs.allowAmazonHomeFor(this, 60_000)
            startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        })

        remotePanel = buildRemotePanel()
        setContentView(FrameLayout(this).apply {
            addView(view, FrameLayout.LayoutParams(-1, -1)); addView(remotePanel, FrameLayout.LayoutParams(-1, -1))
            addView(sheet, FrameLayout.LayoutParams(-1, -1))
        })
        fill()
    }

    private fun fill() {
        val tiles = AppCatalog.allApps(this).map { app ->
            TileView(this, app.label, app.banner, app.icon, AllAppsView.TILE_DP,
                onClick = { AppCatalog.launch(this, app.pkg) },
                onLongPress = { showMenu(app) })
        }
        view.setTiles(tiles)
        tiles.firstOrNull()?.requestFocus()
    }

    /** Hold OK on an app: put it on home (or take it off), or hide it. */
    private fun showMenu(app: ResolvedApp) {
        val homeKey = AppCatalog.homeKeyOf(this, app.pkg)
        val homeOption = if (homeKey == null) "Add to Home" to {
            if (AppCatalog.addToHome(this, app.pkg)) toast("${app.label} added to Home")
            else toast("Home is full (${AppCatalog.MAX_HOME} apps). Remove one first.")
        } else "Remove from Home" to {
            AppCatalog.removeFromHome(this, homeKey); toast("${app.label} removed from Home")
        }
        sheet.show(view, app.label, listOf(
            homeOption,
            "Hide from All Apps" to {
                Prefs.setHidden(this, app.pkg, true)
                toast("${app.label} hidden. Show it again from Setup.")
                fill()
            },
            "Cancel" to {},
        ))
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

    private fun buildRemotePanel(): FrameLayout {
        val url = RemoteInfo.url()
        return FrameLayout(this).apply {
            setBackgroundColor(0xD9000000.toInt()); visibility = View.GONE; isClickable = true
            addView(LinearLayout(this@AllAppsActivity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                addView(D.text(context, "Phone Remote", 22f, D.TEXT_1, "SemiBold"))
                addView(D.text(context, "Scan with your phone's camera", 13f, D.TEXT_2).apply { setPadding(0, D.dp(context, 8), 0, D.dp(context, 24)) })
                addView(ImageView(context).apply {
                    setImageBitmap(RemoteInfo.qr(url)); clipToOutline = true
                    background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = D.dp(context, 16f) }
                    setPadding(D.dp(context, 10), D.dp(context, 10), D.dp(context, 10), D.dp(context, 10))
                }, LinearLayout.LayoutParams(D.dp(context, 200), D.dp(context, 200)))
                addView(D.text(context, url.removePrefix("http://"), 13f, D.TEXT_2, "Medium", tracking = 0.04f)
                    .apply { setPadding(0, D.dp(context, 18), 0, 0) })
            }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
    }

    private fun showRemote() {
        remotePanel.alpha = 0f; remotePanel.visibility = View.VISIBLE
        remotePanel.animate().alpha(1f).setInterpolator(D.EASE).setDuration(D.SLOW).start()
    }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        if (e.action == KeyEvent.ACTION_DOWN) LastMove.record(e.keyCode)
        if (remotePanel.visibility == View.VISIBLE) {
            if (e.action == KeyEvent.ACTION_UP && (e.keyCode == KeyEvent.KEYCODE_BACK || e.keyCode == KeyEvent.KEYCODE_DPAD_CENTER))
                remotePanel.animate().alpha(0f).setDuration(D.FAST).withEndAction { remotePanel.visibility = View.GONE }.start()
            return true
        }
        return super.dispatchKeyEvent(e)
    }
}

/** One-button setup: home-button takeover, debloat, screensaver, speed tweaks. */
class SetupActivity : Activity() {
    private lateinit var log: TextView
    private lateinit var scroll: ScrollView

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val backdrop = PhotoBackdrop(this).apply { setBlur(40f) }
        Backdrop.bitmap?.let { backdrop.show(it, animate = false) }

        log = D.text(this, "", 13f, D.TEXT_2).apply { setLineSpacing(0f, 1.4f) }
        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(log) }

        val buttons = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(label: String, action: () -> Unit) = buttons.addView(PillButton(this, label, action),
            LinearLayout.LayoutParams(-2, -2).apply { rightMargin = D.dp(this@SetupActivity, 12) })
        btn("Run Tune-up") { runAsync { Tuneup.run(this, ::append) } }
        btn("Check for Update") { runAsync { Updater.run(this, ::append) } }
        btn("Test Connection") {
            runAsync { append(if (SelfAdb.isWorking()) "✓ ADB works. The remote and tune-up are ready." else "✗ Can't reach ADB. See the steps above.") }
        }
        btn("Show Hidden Apps") { Prefs.unhideAll(this); append("✓ All hidden apps are back in All Apps.") }
        btn("Undo Everything") { runAsync { Tuneup.restoreAll(this, ::append) } }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(D.dp(context, D.MARGIN_X), D.dp(context, D.MARGIN_TOP), D.dp(context, D.MARGIN_X), D.dp(context, 32))
            addView(D.text(context, "Setup", 22f, D.TEXT_1, "SemiBold"))
            addView(D.text(context,
                "Turn on ADB Debugging in Settings › My Fire TV › Developer Options first. " +
                "If the TV asks “Allow USB debugging?”, tick Always allow and press OK.",
                13f, D.TEXT_2).apply { setLineSpacing(0f, 1.35f); setPadding(0, D.dp(context, 10), D.dp(context, 200), D.dp(context, 24)) })
            addView(buttons)
            addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f).apply { topMargin = D.dp(context, 24) })
        }
        setContentView(FrameLayout(this).apply {
            addView(backdrop, FrameLayout.LayoutParams(-1, -1))
            addView(View(context).apply { setBackgroundColor(0xB3000000.toInt()) }, FrameLayout.LayoutParams(-1, -1))
            addView(content, FrameLayout.LayoutParams(-1, -1))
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
