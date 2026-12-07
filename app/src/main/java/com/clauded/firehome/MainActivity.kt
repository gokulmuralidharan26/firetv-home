package com.clauded.firehome

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.view.KeyEvent
import java.util.Date

/** The home screen: skyline, time, your seven pinned apps (AppCatalog.homePins) plus All Apps. */
class MainActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var home: HomeView
    private var wpIndex = 0
    private var lastTilesKey = ""

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        SelfAdb.init(this)
        RemoteService.start(this)
        home = HomeView(this)
        setContentView(home)
        Backdrop.bitmap?.let { home.backdrop.show(it, animate = false); home.setCredit(Backdrop.credit) }
    }

    private fun refreshTiles() {
        val apps = AppCatalog.homeApps(this)
        val key = apps.joinToString { it.second?.pkg ?: "-" }
        if (key == lastTilesKey && home.grid.childCount > 0) return
        lastTilesKey = key
        val tiles = apps.map { (pin, app) ->
            if (app != null) TileView(this, pin.label, app.banner, app.icon, HomeView.TILE_DP, { AppCatalog.launch(this, app.pkg) })
            else TileView(this, pin.label, null, null, HomeView.TILE_DP, { AppCatalog.openInStore(this, pin.label) })
        } +
            TileView(this, "All Apps", null, DotsDrawable(), HomeView.TILE_DP, { startActivity(Intent(this, AllAppsActivity::class.java)) })
        home.setTiles(tiles)
        tiles.first().requestFocus()
    }

    // ── Idle → screensaver ──────────────────────────────────────
    private val idle = Runnable { startActivity(Intent(this, ScreensaverActivity::class.java)) }
    private fun resetIdle() { h.removeCallbacks(idle); h.postDelayed(idle, Prefs.idleMinutes(this) * 60_000L) }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        resetIdle()
        if (e.action == KeyEvent.ACTION_DOWN) LastMove.record(e.keyCode)
        if (e.keyCode == KeyEvent.KEYCODE_BACK) return true      // Home is the top level: Back does nothing
        return super.dispatchKeyEvent(e)
    }

    private val tick = object : Runnable {
        override fun run() {
            val now = Date()
            val w = Weather.latest
            val meta = DateFormat.format("EEEE, MMMM d", now).toString() +
                    (if (w != null) "  ·  ${w.temp}°  ${w.desc}" else "")
            home.setClock(DateFormat.getTimeFormat(this@MainActivity).format(now).replace(" AM", "").replace(" PM", ""), meta)
            val np = NowPlaying.current(this@MainActivity)
            home.setPlaying(np?.let {
                "${if (it.playing) "▶" else "❚❚"}  ${it.title}" + (if (it.artist.isNotEmpty()) "  —  ${it.artist}" else "") + "  ·  ${it.app}"
            })
            h.postDelayed(this, 1000)
        }
    }

    // A new photo every two minutes, crossfading
    private val rotateBg = object : Runnable {
        override fun run() { showNextBg(); h.postDelayed(this, 120_000) }
    }

    private fun showNextBg() = Net.io.execute {
        Weather.refresh(this)
        val list = Wallpapers.list(this, Prefs.bgSource(this))
        if (list.isEmpty()) return@execute
        val photo = list[wpIndex++ % list.size]
        val bmp = Net.bitmap(this, photo.url) ?: return@execute
        Backdrop.bitmap = bmp; Backdrop.credit = photo.caption
        h.post { home.backdrop.show(bmp); home.setCredit(photo.caption) }
    }

    override fun onResume() {
        super.onResume()
        refreshTiles(); h.post(tick); resetIdle()
        h.postDelayed(rotateBg, if (Backdrop.bitmap == null) 0 else 120_000)
    }

    override fun onPause() { super.onPause(); h.removeCallbacksAndMessages(null) }
}
