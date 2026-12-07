package com.clauded.firehome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.android.resources.Keyboard
import com.android.resources.Navigation
import com.android.resources.ScreenOrientation
import com.android.resources.TouchScreen
import com.android.resources.UiMode
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random

/**
 * Renders FireHome's screens at the TV's real size (1920×1080) so the design can be reviewed
 * without a TV. Run: ./gradlew recordPaparazziRelease  → app/src/test/snapshots/images/
 * App artwork and the photo here are stand-ins drawn in code.
 */
class DesignShots {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig(
            screenWidth = 1920, screenHeight = 1080, xdpi = 320, ydpi = 320, density = Density.XHIGH,
            orientation = ScreenOrientation.LANDSCAPE, uiMode = UiMode.TELEVISION, softButtons = false,
            navigation = Navigation.DPAD, touchScreen = TouchScreen.NOTOUCH, keyboard = Keyboard.NOKEY,
        ),
        theme = "android:Theme.DeviceDefault.NoActionBar.Fullscreen",
        maxPercentDifference = 1.0,
    )

    private val ctx: Context get() = paparazzi.context

    /** A dusk skyline stand-in for the real NYC photos. */
    private fun skyline(): Bitmap {
        val w = 1920; val h = 1080
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(0xFF0E1630.toInt(), 0xFF2B3A67.toInt(), 0xFF8A5A7A.toInt(), 0xFFE39A6B.toInt()),
            floatArrayOf(0f, 0.45f, 0.72f, 0.9f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p); p.shader = null
        val r = Random(7)
        for (layer in 0..1) {
            var x = -20f
            while (x < w) {
                val bw = 40f + r.nextFloat() * 90f
                val bh = (if (layer == 0) 260f else 160f) + r.nextFloat() * (if (layer == 0) 520f else 320f)
                p.color = if (layer == 0) 0xFF141A2E.toInt() else 0xFF0A0D18.toInt()
                val top = h - bh
                c.drawRect(x, top, x + bw, h.toFloat(), p)
                if (r.nextFloat() < 0.15f) c.drawRect(x + bw / 2 - 3, top - 60, x + bw / 2 + 3, top, p)
                p.color = 0xCCFFD58A.toInt()
                var wy = top + 14
                while (wy < h - 10) { var wx = x + 8; while (wx < x + bw - 8) { if (r.nextFloat() < 0.28f) c.drawRect(wx, wy, wx + 5, wy + 7, p); wx += 12 }; wy += 16 }
                x += bw + 4
            }
        }
        return bmp
    }

    private fun banner(text: String, bg: Int, fg: Int = Color.WHITE): Drawable {
        val bmp = Bitmap.createBitmap(320, 180, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); c.drawColor(bg)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fg; textSize = 40f; typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
        c.drawText(text, 160f, 104f, p)
        return BitmapDrawable(ctx.resources, bmp)
    }

    private fun icon(bg: Int): Drawable {
        val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp); val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = bg }
        c.drawRoundRect(0f, 0f, 96f, 96f, 22f, 22f, p)
        return BitmapDrawable(ctx.resources, bmp)
    }

    private fun recentTiles(): List<TileView> {
        val apps = listOf(
            Triple("Netflix", banner("NETFLIX", 0xFF000000.toInt(), 0xFFE50914.toInt()), null),
            Triple("YouTube", banner("YouTube", 0xFF0F0F0F.toInt()), null),
            Triple("Prime Video", banner("prime video", 0xFF00A8E1.toInt()), null),
            Triple("Spotify", banner("Spotify", 0xFF121212.toInt(), 0xFF1DB954.toInt()), null),
            Triple("HBO Max", banner("max", 0xFF002BE7.toInt()), null),
            Triple("Hulu", banner("hulu", 0xFF0B0C0F.toInt(), 0xFF1CE783.toInt()), null),
            Triple("Silk Browser", null, icon(0xFF3D7BF7.toInt())),
        )
        val tiles = apps.map { (l, b, i) -> TileView(ctx, l, b, i, HomeView.TILE_DP, {}) }
        return tiles + TileView(ctx, "All Apps", null, DotsDrawable(), HomeView.TILE_DP, {})
    }

    private fun home(focusIndex: Int?): HomeView {
        Backdrop.bitmap = skyline()
        return HomeView(ctx).apply {
            backdrop.show(Backdrop.bitmap!!, animate = false)
            setClock("9:41", "Sunday, December 7  ·  38°  Cloudy")
            setCredit("Manhattan skyline from Brooklyn Bridge Park · Photo: A. Photographer, CC BY-SA 4.0")
            val t = recentTiles(); setTiles(t)
            focusIndex?.let { t[it].showFocusedStatic() }
        }
    }

    @Test fun home_idle() = paparazzi.snapshot(home(null))
    @Test fun home_focused() = paparazzi.snapshot(home(0))
    @Test fun home_playing() = paparazzi.snapshot(home(2).apply { setPlaying("▶  Espresso  —  Sabrina Carpenter  ·  Spotify") })

    @Test fun all_apps() {
        Backdrop.bitmap = skyline()
        val v = AllAppsView(ctx)
        v.backdrop.show(Backdrop.bitmap!!, animate = false)
        listOf("Remote", "Screensaver", "Setup", "Settings").forEach { v.addPill(PillButton(ctx, it) {}) }
        val names = listOf("Amazon Music", "Amazon Silk", "Appstore", "Downloader", "HBO Max", "Hulu", "Netflix", "Plex",
            "Prime Video", "Spotify", "Twitch", "YouTube", "Disney+", "Peacock", "Paramount+", "Tubi", "Pluto TV", "ESPN")
        val colors = listOf(0xFF2E4A8C, 0xFF1F7A5C, 0xFF7A1F3D, 0xFFE07A1F, 0xFF002BE7, 0xFF1CE783, 0xFFE50914, 0xFFE5A00D, 0xFF00A8E1)
        val tiles = names.mapIndexed { i, n ->
            if (i % 3 == 1) TileView(ctx, n, null, icon(colors[i % colors.size].toInt()), AllAppsView.TILE_DP, {})
            else TileView(ctx, n, banner(n, colors[i % colors.size].toInt()), null, AllAppsView.TILE_DP, {})
        }
        v.setTiles(tiles)
        tiles[7].showFocusedStatic()
        paparazzi.snapshot(v)
    }
}
