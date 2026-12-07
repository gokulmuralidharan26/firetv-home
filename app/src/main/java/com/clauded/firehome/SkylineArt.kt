package com.clauded.firehome

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import kotlin.random.Random

/**
 * An illustrated city skyline at dusk, drawn in code: a deep-blue-to-sunset sky, two layers of
 * towers (some with spires) and scattered warm lit windows. Each [seed] gives a different skyline
 * in the same style. Nothing to download, so it appears instantly and works offline.
 */
object SkylineArt {
    fun render(seed: Int, w: Int = 1920, h: Int = 1080): Bitmap {
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val sx = w / 1920f; val sy = h / 1080f

        p.shader = LinearGradient(0f, 0f, 0f, h.toFloat(),
            intArrayOf(0xFF0E1630.toInt(), 0xFF2B3A67.toInt(), 0xFF8A5A7A.toInt(), 0xFFE39A6B.toInt()),
            floatArrayOf(0f, 0.45f, 0.72f, 0.9f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w.toFloat(), h.toFloat(), p)
        p.shader = null

        val r = Random(seed)
        for (layer in 0..1) {
            var x = -20f * sx
            while (x < w) {
                val bw = (40f + r.nextFloat() * 90f) * sx
                val bh = ((if (layer == 0) 260f else 160f) + r.nextFloat() * (if (layer == 0) 520f else 320f)) * sy
                p.color = if (layer == 0) 0xFF141A2E.toInt() else 0xFF0A0D18.toInt()
                val top = h - bh
                c.drawRect(x, top, x + bw, h.toFloat(), p)
                if (r.nextFloat() < 0.15f) c.drawRect(x + bw / 2 - 3 * sx, top - 60 * sy, x + bw / 2 + 3 * sx, top, p)
                p.color = 0xCCFFD58A.toInt()
                var wy = top + 14 * sy
                while (wy < h - 10 * sy) {
                    var wx = x + 8 * sx
                    while (wx < x + bw - 8 * sx) {
                        if (r.nextFloat() < 0.28f) c.drawRect(wx, wy, wx + 5 * sx, wy + 7 * sy, p)
                        wx += 12 * sx
                    }
                    wy += 16 * sy
                }
                x += bw + 4 * sx
            }
        }
        return bmp
    }
}
