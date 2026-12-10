package com.clauded.firehome

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.dreams.DreamService
import android.text.format.DateFormat
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Date
import kotlin.random.Random

/**
 * Full-screen photo slideshow with a slow "Ken Burns" pan/zoom, a big clock, the weather and
 * whatever is playing. Used as the idle wallpaper on the home screen and as the TV screensaver.
 */
class AmbientView(ctx: Context) : FrameLayout(ctx) {
    private val a = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP }
    private val b = ImageView(ctx).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = 0f }
    private val clock = ui(ctx).text("", 44f, Color.WHITE).apply { gravity = Gravity.END }
    private val date = ui(ctx).text("", 18f, 0xDDFFFFFF.toInt()).apply { gravity = Gravity.END }
    private val weather = ui(ctx).text("", 18f, 0xDDFFFFFF.toInt()).apply { gravity = Gravity.END }
    private val caption = ui(ctx).text("", 22f, Color.WHITE)
    private val playing = ui(ctx).text("", 18f, 0xEEFFFFFF.toInt()).apply { gravity = Gravity.END }
    private val h = Handler(Looper.getMainLooper())
    private var idx = 0
    private var front = a
    private var city: CityScape? = null
    private val qr = ImageView(ctx).apply {
        clipToOutline = true
        background = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = ui(ctx).dp(10).toFloat() }
        val pad = ui(ctx).dp(6); setPadding(pad, pad, pad, pad)
    }
    private val remoteCard = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; alpha = 0.9f
        addView(qr, LinearLayout.LayoutParams(ui(ctx).dp(96), ui(ctx).dp(96)))
        addView(ui(ctx).text("Phone remote", 12f, 0xCCFFFFFF.toInt()).apply { setPadding(0, ui(ctx).dp(8), 0, 0) })
    }
    private var url = ""
    private val scrim = View(ctx).apply {
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(0x66000000, 0x00000000, 0x00000000, 0x88000000.toInt()))
    }

    init {
        setBackgroundColor(Color.BLACK)
        addView(a, LayoutParams(-1, -1)); addView(b, LayoutParams(-1, -1))
        // Gentle shading top-right (time) and bottom (place name)
        addView(scrim, LayoutParams(-1, -1))
        // Time, date, weather and what's playing: small, top-right
        val info = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.END
            addView(clock); addView(date); addView(weather); addView(playing)
        }
        addView(info, LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply {
            setMargins(0, ui(ctx).dp(40), ui(ctx).dp(56), 0)
        })
        // Where the photo was taken, bottom-left
        // Phone remote QR, small, bottom-right
        addView(remoteCard, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.END).apply {
            setMargins(0, 0, ui(ctx).dp(56), ui(ctx).dp(44))
        })
        addView(caption, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.START).apply {
            setMargins(ui(ctx).dp(56), 0, ui(ctx).dp(200), ui(ctx).dp(44))
        })
    }

    private val tick = object : Runnable {
        override fun run() {
            val now = Date()
            clock.text = DateFormat.getTimeFormat(context).format(now)
            date.text = DateFormat.format("EEEE, MMMM d", now)
            Weather.latest?.let { weather.text = "${it.icon}  ${it.temp}°" }
            val np = NowPlaying.current(context)
            playing.text = if (np != null && np.playing) "♪  ${np.title}${if (np.artist.isNotEmpty()) " — " + np.artist else ""}" else ""
            playing.visibility = if (playing.text.isEmpty()) GONE else VISIBLE
            val u = RemoteInfo.url()
            if (u != url) { url = u; qr.setImageBitmap(RemoteInfo.qr(u, ui(context).dp(84))) }
            remoteCard.visibility = if (u.contains("no-network")) GONE else VISIBLE
            // Nudge the card a few pixels each minute so it never sits in one spot for hours
            val m = (now.time / 60_000L).toInt()
            remoteCard.translationX = ((m * 7) % 13 - 6) * resources.displayMetrics.density
            remoteCard.translationY = ((m * 5) % 11 - 5) * resources.displayMetrics.density
            h.postDelayed(this, 1000)
        }
    }

    private val next = object : Runnable {
        override fun run() { showNext(); h.postDelayed(this, 20_000) }
    }

    private fun showNext() {
        Net.io.execute {
            val list = Wallpapers.list(context, Prefs.saverSource(context))
            if (list.isEmpty()) return@execute
            val photo = list[idx++ % list.size]
            val url = photo.url; val cap = photo.caption
            val bmp = Net.bitmap(context, url) ?: return@execute
            Weather.refresh(context)
            h.post {
                val back = if (front === a) b else a
                back.setImageBitmap(bmp)
                back.scaleX = 1.0f; back.scaleY = 1.0f; back.translationX = 0f; back.translationY = 0f
                back.animate().alpha(1f).setDuration(2500).start()
                front.animate().alpha(0f).setDuration(2500).start()
                // Slow zoom + drift
                val dx = (Random.nextFloat() - 0.5f) * width * 0.06f
                val dy = (Random.nextFloat() - 0.5f) * height * 0.06f
                back.animate().scaleX(1.12f).scaleY(1.12f).translationX(dx).translationY(dy)
                    .setDuration(24_000).start()
                front = back
                caption.alpha = 0f; caption.text = cap
                caption.animate().alpha(1f).setStartDelay(1200).setDuration(1200).start()
            }
        }
    }

    fun start() {
        h.post(tick)
        if (Prefs.saverSource(context) == "city") {
            // The animated city instead of photos
            if (city == null) city = CityScape(context).also { addView(it, 0, LayoutParams(-1, -1)) }
            city?.visibility = VISIBLE
            a.visibility = GONE; b.visibility = GONE; scrim.visibility = GONE; caption.text = ""
        } else {
            city?.let { removeView(it) }; city = null
            a.visibility = VISIBLE; b.visibility = VISIBLE; scrim.visibility = VISIBLE
            h.post(next)
        }
    }
    fun stop() { h.removeCallbacksAndMessages(null) }
}

/** Shown after the home screen sits idle. Any button (or the phone remote) wakes it. */
class ScreensaverActivity : Activity() {
    private lateinit var view: AmbientView
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        view = AmbientView(this); setContentView(view)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        current = this
    }
    override fun onResume() { super.onResume(); view.start() }
    override fun onPause() { super.onPause(); view.stop() }
    override fun onDestroy() { if (current === this) current = null; super.onDestroy() }
    override fun dispatchKeyEvent(e: KeyEvent): Boolean { if (e.action == KeyEvent.ACTION_UP) finish(); return true }
    override fun dispatchTouchEvent(e: MotionEvent): Boolean { finish(); return true }
    companion object { @Volatile var current: ScreensaverActivity? = null }
}

/** Same thing as a system screensaver, so it also appears while other apps are idle. */
class AmbientDream : DreamService() {
    private var view: AmbientView? = null
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        isInteractive = false; isFullscreen = true
        view = AmbientView(this).also { setContentView(it) }
    }
    override fun onDreamingStarted() { super.onDreamingStarted(); view?.start() }
    override fun onDreamingStopped() { view?.stop(); super.onDreamingStopped() }
}
