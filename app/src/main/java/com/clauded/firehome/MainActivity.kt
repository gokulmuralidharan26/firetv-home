package com.clauded.firehome

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.format.DateFormat
import android.os.SystemClock
import android.view.KeyEvent
import android.widget.FrameLayout
import android.widget.Toast
import java.util.Date

/**
 * The home screen: skyline, time, your home apps plus All Apps.
 * Hold OK on an app to move it or take it off home. Press Back 10 times to fall back to Amazon's home.
 */
class MainActivity : Activity() {
    private val h = Handler(Looper.getMainLooper())
    private lateinit var home: HomeView
    private var wpIndex = 0
    private var lastTilesKey = ""
    private lateinit var sheet: ActionSheet
    private var items = listOf<AppCatalog.HomeItem>()
    private var tiles = listOf<TileView>()
    private var moving = -1                      // index of the app being moved, or -1
    private val backPresses = ArrayList<Long>()

    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        SelfAdb.init(this)
        RemoteService.start(this)
        home = HomeView(this)
        sheet = ActionSheet(this)
        setContentView(FrameLayout(this).apply {
            addView(home, FrameLayout.LayoutParams(-1, -1)); addView(sheet, FrameLayout.LayoutParams(-1, -1))
        })
        Backdrop.bitmap?.let { home.backdrop.show(it, animate = false); home.setCredit(Backdrop.credit) }
    }

    private fun refreshTiles(force: Boolean = false, focus: Int = 0) {
        val apps = AppCatalog.homeApps(this)
        val key = apps.joinToString { it.key + "=" + (it.app?.pkg ?: "-") }
        if (!force && key == lastTilesKey && home.grid.childCount > 0) return
        lastTilesKey = key
        items = apps
        tiles = apps.mapIndexed { i, item ->
            val app = item.app
            TileView(this, item.label, app?.banner, app?.icon, HomeView.TILE_DP,
                onClick = { if (app != null) AppCatalog.launch(this, app.pkg) else AppCatalog.openInStore(this, item.label) },
                onLongPress = { showMenu(i) })
        } + TileView(this, "All Apps", null, DotsDrawable(), HomeView.TILE_DP, { startActivity(Intent(this, AllAppsActivity::class.java)) })
        home.setTiles(tiles)
        tiles[focus.coerceIn(0, tiles.size - 1)].requestFocus()
    }

    // ── Hold OK: move or remove ─────────────────────────────────
    private fun showMenu(i: Int) {
        val item = items[i]
        sheet.show(home, item.label, listOf(
            "Move" to { startMove(i) },
            "Remove from Home" to {
                AppCatalog.removeFromHome(this, item.key)
                refreshTiles(force = true, focus = i)
            },
            "Cancel" to {},
        ))
    }

    private fun startMove(i: Int) {
        moving = i
        tiles[i].requestFocus(); tiles[i].setLifted(true)
        home.setHint("Move with the arrows  ·  OK when done")
    }

    private fun moveBy(step: Int) {
        val to = moving + step
        if (to < 0 || to >= items.size) return
        val keys = items.map { it.key }.toMutableList()
        java.util.Collections.swap(keys, moving, to)
        items = items.toMutableList().also { java.util.Collections.swap(it, moving, to) }
        tiles = tiles.toMutableList().also { java.util.Collections.swap(it, moving, to) }
        AppCatalog.setHomeOrder(this, keys)
        lastTilesKey = ""
        home.setTiles(tiles)
        moving = to
        tiles[to].requestFocus(); tiles[to].setLifted(true)
    }

    private fun endMove() {
        val at = moving
        moving = -1
        home.setHint(null)
        refreshTiles(force = true, focus = at)
    }

    // ── Failsafe: Back ×10 → Amazon's own home ──────────────────
    private fun countBack() {
        val now = SystemClock.elapsedRealtime()
        backPresses += now
        backPresses.removeAll { now - it > 6_000 }
        val left = 10 - backPresses.size
        when {
            left <= 0 -> {
                backPresses.clear(); home.setHint(null)
                Prefs.allowAmazonHomeFor(this, 12 * 3600_000L)
                Toast.makeText(this, "FireHome is paused. Open FireHome from your apps to turn it back on.", Toast.LENGTH_LONG).show()
                try {
                    startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
                        .setPackage("com.amazon.tv.launcher").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {}
            }
            backPresses.size >= 5 -> home.setHint("Press Back $left more time${if (left == 1) "" else "s"} to leave FireHome")
        }
        h.removeCallbacks(clearBackHint); h.postDelayed(clearBackHint, 6_000)
    }
    private val clearBackHint = Runnable { backPresses.clear(); if (moving < 0) home.setHint(null) }

    // ── Idle → screensaver ──────────────────────────────────────
    private val idle = Runnable { startActivity(Intent(this, ScreensaverActivity::class.java)) }
    private fun resetIdle() { h.removeCallbacks(idle); h.postDelayed(idle, Prefs.idleMinutes(this) * 60_000L) }

    override fun dispatchKeyEvent(e: KeyEvent): Boolean {
        resetIdle()
        if (e.action == KeyEvent.ACTION_DOWN) LastMove.record(e.keyCode)
        if (sheet.isShowing) return super.dispatchKeyEvent(e)
        if (moving >= 0) {
            if (e.action == KeyEvent.ACTION_DOWN) when (e.keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> moveBy(-1)
                KeyEvent.KEYCODE_DPAD_RIGHT -> moveBy(1)
                KeyEvent.KEYCODE_DPAD_UP -> moveBy(-HomeView.COLS)
                KeyEvent.KEYCODE_DPAD_DOWN -> moveBy(HomeView.COLS)
            }
            if (e.action == KeyEvent.ACTION_UP && e.keyCode in listOf(KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_BACK)) endMove()
            return true
        }
        if (e.keyCode == KeyEvent.KEYCODE_BACK) {                // Home is the top level: Back only counts toward the failsafe
            if (e.action == KeyEvent.ACTION_UP) countBack()
            return true
        }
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
        Prefs.stopAllowingAmazonHome(this)     // back in FireHome: the Home button comes here again
        refreshTiles(); h.post(tick); resetIdle()
        h.postDelayed(rotateBg, if (Backdrop.bitmap == null) 0 else 120_000)
    }

    override fun onPause() {
        super.onPause(); h.removeCallbacksAndMessages(null)
        if (moving >= 0) endMove()
        sheet.hide(restoreFocus = false)
    }
}
