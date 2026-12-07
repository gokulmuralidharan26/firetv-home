package com.clauded.firehome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * The screensaver city: a night skyline that drifts by, drawn live.
 *
 * Three layers of towers slide past at different speeds (far ones slowest), so it feels like a
 * slow camera pan. Windows flicker on and off, antenna lights blink, cars stream along an elevated
 * highway, and the whole city is mirrored in the river below. Now and then a plane or a shooting
 * star crosses the sky. Everything heavy is drawn once into bitmaps; each frame only slides them.
 */
class CityScape(c: Context) : View(c) {
    /** For design previews: draw one still frame at this many seconds in. */
    var fixedT: Float? = null

    private val start = SystemClock.uptimeMillis()
    private var w = 0f
    private var h = 0f
    private var u = 1f                         // 1 unit = 1px at 1080p
    private var groundY = 0f
    private var waterTop = 0f

    private class Layer(val bmp: Bitmap, val top: Float, val speed: Float, val reflect: Int,
                        val blinkers: FloatArray, val flickers: List<RectF>)

    private val layers = ArrayList<Layer>()
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bp = Paint(Paint.FILTER_BITMAP_FLAG)
    private var skyShader: Shader? = null
    private var hazeFar: Shader? = null
    private var hazeMid: Shader? = null
    private var waterShader: Shader? = null
    private lateinit var glowWarm: Bitmap
    private lateinit var glowRed: Bitmap
    private lateinit var glowWhite: Bitmap
    private lateinit var glowMoon: Bitmap
    private val stars = ArrayList<FloatArray>()      // x, y, radius, phase, speed
    private val shimmer = ArrayList<FloatArray>()    // x, y, width, phase
    private val laneA = ArrayList<FloatArray>()      // start, length
    private val laneB = ArrayList<FloatArray>()
    private val tmp = RectF()

    override fun onSizeChanged(nw: Int, nh: Int, ow: Int, oh: Int) {
        if (nw > 0 && nh > 0) build(nw, nh)
    }

    private fun build(width: Int, height: Int) {
        layers.forEach { it.bmp.recycle() }; layers.clear()
        w = width.toFloat(); h = height.toFloat(); u = h / 1080f
        groundY = h * 0.78f
        waterTop = groundY + 20 * u
        val r = Random(System.currentTimeMillis() / 86_400_000L)    // a new city each day

        skyShader = LinearGradient(0f, 0f, 0f, groundY,
            intArrayOf(0xFF050817.toInt(), 0xFF101842.toInt(), 0xFF2E2860.toInt(), 0xFF7A4A72.toInt(), 0xFFC7766E.toInt()),
            floatArrayOf(0f, 0.42f, 0.7f, 0.9f, 1f), Shader.TileMode.CLAMP)
        hazeFar = LinearGradient(0f, groundY - h * 0.3f, 0f, groundY,
            intArrayOf(0x00C7766E, 0x66C7766E), null, Shader.TileMode.CLAMP)
        hazeMid = LinearGradient(0f, groundY - h * 0.2f, 0f, groundY,
            intArrayOf(0x002E2860, 0x552E2860), null, Shader.TileMode.CLAMP)
        waterShader = LinearGradient(0f, waterTop, 0f, h,
            intArrayOf(0x26050814, 0xB3050814.toInt(), 0xF0050814.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)

        glowWarm = glow(0xFFFFD9A0.toInt()); glowRed = glow(0xFFFF3B30.toInt())
        glowWhite = glow(0xFFFFFFFF.toInt()); glowMoon = glow(0xFFFFF1D6.toInt())

        //               minH   maxH   minW  maxW  body                   rim                    lit    win  spires tanks speed reflect
        layers += layer(r, 0.20f, 0.52f, 40f, 110f, 0xFF262D58.toInt(), 0xFF4B4A80.toInt(), 0.10f, 3f, 0.30f, 0f, 5f, 0)
        layers += layer(r, 0.14f, 0.58f, 55f, 140f, 0xFF171C3E.toInt(), 0xFF3F3A68.toInt(), 0.22f, 4f, 0.30f, 0.15f, 13f, 0)
        layers += layer(r, 0.07f, 0.30f, 80f, 190f, 0xFF0B0E20.toInt(), 0xFF2D2A4C.toInt(), 0.30f, 5f, 0.10f, 0.40f, 28f, 110)

        stars.clear()
        repeat(160) {
            stars += floatArrayOf(r.nextFloat() * w, r.nextFloat() * r.nextFloat() * h * 0.6f,
                (0.6f + r.nextFloat() * 1.3f) * u, r.nextFloat() * 6.28f, 0.4f + r.nextFloat() * 1.6f)
        }
        shimmer.clear()
        repeat(90) {
            shimmer += floatArrayOf(r.nextFloat() * w, waterTop + 6 * u + r.nextFloat() * (h - waterTop - 10 * u),
                (6f + r.nextFloat() * 28f) * u, r.nextFloat() * 6.28f)
        }
        laneA.clear(); laneB.clear()
        val loop = w + 400 * u
        repeat(10) { laneA += floatArrayOf(r.nextFloat() * loop, (30f + r.nextFloat() * 14f) * u) }
        repeat(10) { laneB += floatArrayOf(r.nextFloat() * loop, (26f + r.nextFloat() * 12f) * u) }
    }

    /** A radial glow: bright middle fading to nothing. Drawn scaled to any size. */
    private fun glow(color: Int): Bitmap {
        val s = 64
        val b = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val gp = Paint(Paint.ANTI_ALIAS_FLAG)
        val rgb = color and 0xFFFFFF
        gp.shader = RadialGradient(s / 2f, s / 2f, s / 2f,
            intArrayOf(color, rgb or 0x59000000, rgb), floatArrayOf(0f, 0.22f, 1f), Shader.TileMode.CLAMP)
        Canvas(b).drawCircle(s / 2f, s / 2f, s / 2f, gp)
        return b
    }

    /** One seamless, repeating strip of buildings. */
    private fun layer(r: Random, minH: Float, maxH: Float, minW: Float, maxW: Float, body: Int, rim: Int,
                      lit: Float, win: Float, spires: Float, tanks: Float, speed: Float, reflect: Int): Layer {
        val tileW = w.toInt()
        val lh = ((maxH + 0.12f) * h).toInt()
        val bmp = Bitmap.createBitmap(tileW, lh, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val lp = Paint(Paint.ANTI_ALIAS_FLAG)
        val blink = ArrayList<Float>()
        val flick = ArrayList<RectF>()

        // Slots that add up to exactly the tile width, so the strip repeats without a seam
        val slots = ArrayList<Float>()
        var sum = 0f
        while (sum < tileW) { val s = (minW + r.nextFloat() * (maxW - minW)) * u; slots += s; sum += s }
        val k = tileW / sum
        var x = 0f
        for (slot in slots.map { it * k }) {
            val gap = r.nextFloat() * 8 * u
            val bw = slot - gap
            val bx = x + gap / 2
            x += slot
            val bh = (minH + r.nextFloat() * (maxH - minH)) * h
            val top = lh - bh
            lp.color = body
            cv.drawRect(bx, top, bx + bw, lh.toFloat(), lp)
            var roof = top
            var roofX = bx; var roofW = bw
            val style = r.nextFloat()
            when {
                style < 0.25f && bw > 60 * u -> {              // art deco setbacks
                    repeat(1 + r.nextInt(3)) {
                        val nw = roofW * (0.62f + r.nextFloat() * 0.15f)
                        val nx = roofX + (roofW - nw) / 2
                        val th = (18f + r.nextFloat() * 46f) * u
                        lp.color = body; cv.drawRect(nx, roof - th, nx + nw, roof, lp)
                        lp.color = rim; cv.drawRect(nx, roof - th, nx + nw, roof - th + 1.5f * u, lp)
                        roof -= th; roofX = nx; roofW = nw
                    }
                }
                style < 0.36f -> {                              // pointed crown
                    val ph = bw * (0.25f + r.nextFloat() * 0.35f)
                    val path = Path().apply { moveTo(bx, top); lineTo(bx + bw / 2, top - ph); lineTo(bx + bw, top); close() }
                    lp.color = body; cv.drawPath(path, lp)
                    roof = top - ph; roofX = bx + bw / 2 - 1; roofW = 2f
                }
            }
            lp.color = rim; cv.drawRect(bx, top, bx + bw, top + 1.5f * u, lp)    // dusk light on the roof edge

            if (style >= 0.36f && r.nextFloat() < tanks) {    // rooftop water tank
                val tw = (12f + r.nextFloat() * 8f) * u
                val tx = bx + bw * (0.2f + r.nextFloat() * 0.5f)
                val legs = 7 * u; val th = tw * 1.1f
                lp.color = body
                cv.drawRect(tx + 1.5f * u, top - legs, tx + 3f * u, top, lp)
                cv.drawRect(tx + tw - 3f * u, top - legs, tx + tw - 1.5f * u, top, lp)
                cv.drawRect(tx, top - legs - th, tx + tw, top - legs, lp)
                cv.drawPath(Path().apply {
                    moveTo(tx - 1 * u, top - legs - th); lineTo(tx + tw / 2, top - legs - th - tw * 0.45f); lineTo(tx + tw + 1 * u, top - legs - th); close()
                }, lp)
            }
            if (r.nextFloat() < spires) {                       // antenna with a red light
                val ax = roofX + roofW / 2
                val ah = (28f + r.nextFloat() * 80f) * u
                lp.color = body
                cv.drawRect(ax - 1.3f * u, roof - ah, ax + 1.3f * u, roof, lp)
                blink += ax; blink += roof - ah
            }

            // Windows: each building gets its own density and tint
            val density = lit * (0.35f + r.nextFloat() * 1.3f)
            val cool = r.nextFloat() < 0.22f
            val ww = win * u; val wh = ww * 1.45f
            val colStep = ww * 2.3f; val rowStep = wh * 1.9f
            var wy = top + 8 * u
            while (wy < lh - 6 * u) {
                var wx = bx + 5 * u
                while (wx < bx + bw - 5 * u - ww) {
                    val roll = r.nextFloat()
                    if (roll < density) {
                        val a = 0x99 + r.nextInt(0x66)
                        lp.color = (a shl 24) or (if (cool) 0xCFE2FF else if (r.nextFloat() < 0.15f) 0xFFF1C9 else 0xFFD08A)
                        cv.drawRect(wx, wy, wx + ww, wy + wh, lp)
                    } else if (roll > 0.995f && flick.size < 40) {
                        flick += RectF(wx, wy, wx + ww, wy + wh)
                    }
                    wx += colStep
                }
                wy += rowStep
            }
        }
        return Layer(bmp, groundY + 6 * u - lh, speed, reflect, blink.toFloatArray(), flick)
    }

    private fun wrap(v: Float, m: Float) = ((v % m) + m) % m

    private fun drawGlow(cv: Canvas, b: Bitmap, cx: Float, cy: Float, rad: Float, alpha: Int) {
        tmp.set(cx - rad, cy - rad, cx + rad, cy + rad)
        bp.alpha = alpha.coerceIn(0, 255)
        cv.drawBitmap(b, null, tmp, bp)
        bp.alpha = 255
    }

    override fun onDraw(cv: Canvas) {
        if (layers.isEmpty()) return
        val t = fixedT ?: ((SystemClock.uptimeMillis() - start) / 1000f)

        // Sky, stars, moon
        p.shader = skyShader; cv.drawRect(0f, 0f, w, groundY, p); p.shader = null
        for (s in stars) {
            val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * s[4] + s[3]))
            p.color = 0xFFFFFFFF.toInt(); p.alpha = (tw * 255 * (1f - s[1] / (h * 0.7f))).toInt().coerceIn(0, 255)
            cv.drawCircle(s[0], s[1], s[2], p)
        }
        p.alpha = 255
        val mx = w * 0.17f; val my = h * 0.19f; val mr = 34 * u
        drawGlow(cv, glowMoon, mx, my, mr * 5f, 70)
        p.color = 0xFFF4ECD6.toInt(); cv.drawCircle(mx, my, mr, p)
        p.color = 0x1A3A2A10; cv.drawCircle(mx - 10 * u, my - 6 * u, 8 * u, p); cv.drawCircle(mx + 9 * u, my + 10 * u, 6 * u, p)
        p.color = 0x123A2A10; cv.drawCircle(mx + 12 * u, my - 12 * u, 4 * u, p)

        drawPlane(cv, t)
        drawShootingStar(cv, t)

        // Skyline layers, far to near, with haze in between
        for ((i, l) in layers.withIndex()) {
            val off = wrap(t * l.speed * u, w)
            cv.drawBitmap(l.bmp, -off, l.top, bp)
            cv.drawBitmap(l.bmp, w - off, l.top, bp)
            // Windows that switch on and off
            p.color = 0xE6FFD08A.toInt()
            for ((j, f) in l.flickers.withIndex()) {
                if (sin(t * 0.21f + j * 1.7f + i) > 0.55f) {
                    val fx = wrap(f.left - off, w)
                    cv.drawRect(fx, l.top + f.top, fx + f.width(), l.top + f.bottom, p)
                }
            }
            // Blinking antenna lights
            var b = 0
            while (b < l.blinkers.size) {
                val phase = (t + b * 0.29f) % 1.8f
                if (phase < 0.35f) {
                    val bx = wrap(l.blinkers[b] - off, w)
                    drawGlow(cv, glowRed, bx, l.top + l.blinkers[b + 1], 9 * u, (255 * sin(phase / 0.35f * PI).toFloat()).toInt())
                }
                b += 2
            }
            if (i == 0) { p.shader = hazeFar; cv.drawRect(0f, groundY - h * 0.3f, w, groundY, p); p.shader = null }
            if (i == 1) { p.shader = hazeMid; cv.drawRect(0f, groundY - h * 0.2f, w, groundY, p); p.shader = null }
        }

        drawWater(cv, t)
        drawHighway(cv, t)
        if (fixedT == null) postInvalidateOnAnimation()
    }

    private fun drawHighway(cv: Canvas, t: Float) {
        val deckH = waterTop - groundY
        // Lamps on the deck, sliding past fastest of all
        val spacing = 300 * u
        val off = wrap(t * 55 * u, spacing)
        var lx = -off
        while (lx < w + spacing) {
            p.color = 0xFF070912.toInt()
            cv.drawRect(lx, groundY - 46 * u, lx + 2.5f * u, groundY, p)
            cv.drawRect(lx, groundY - 46 * u, lx + 14 * u, groundY - 44 * u, p)
            drawGlow(cv, glowWarm, lx + 13 * u, groundY - 42 * u, 26 * u, 230)
            lx += spacing
        }
        // Far lane: heading left
        val loop = w + 400 * u
        for (car in laneB) {
            val x = loop - wrap(car[0] + t * 150 * u, loop) - 200 * u
            val len = car[1]; val y = groundY - 3 * u
            p.color = 0xFF0A0C18.toInt(); cv.drawRect(x, y - 8 * u, x + len, y, p)
            drawGlow(cv, glowWhite, x, y - 4 * u, 16 * u, 235)
            drawGlow(cv, glowRed, x + len, y - 4 * u, 9 * u, 220)
        }
        // Near lane: heading right
        for (car in laneA) {
            val x = wrap(car[0] + t * 115 * u, loop) - 200 * u
            val len = car[1]; val y = groundY + 4 * u
            p.color = 0xFF0C0E1A.toInt(); cv.drawRect(x, y - 10 * u, x + len, y, p)
            drawGlow(cv, glowWarm, x + len, y - 5 * u, 20 * u, 250)
            drawGlow(cv, glowRed, x, y - 5 * u, 10 * u, 235)
        }
        // The deck itself, with a lit railing line
        p.color = 0xFF04060D.toInt(); cv.drawRect(0f, groundY + 4 * u, w, groundY + deckH, p)
        p.color = 0xFF2A2440.toInt(); cv.drawRect(0f, groundY + 4 * u, w, groundY + 5.5f * u, p)
    }

    private fun drawWater(cv: Canvas, t: Float) {
        p.color = 0xFF060914.toInt(); cv.drawRect(0f, waterTop, w, h, p)
        // The skyline, mirrored and squashed, wobbling a little
        cv.save()
        cv.clipRect(0f, waterTop, w, h)
        for (l in layers) {
            if (l.reflect == 0) continue
            val off = wrap(t * l.speed * u, w)
            val lh = l.bmp.height.toFloat()
            val bottom = l.top + lh                        // where this layer meets the ground
            cv.save()
            cv.translate(0f, waterTop)
            cv.scale(1f, -0.6f)
            cv.translate(sin(t * 0.7f) * 1.5f * u, -bottom)
            bp.alpha = l.reflect
            cv.drawBitmap(l.bmp, -off, l.top, bp)
            cv.drawBitmap(l.bmp, w - off, l.top, bp)
            bp.alpha = 255
            cv.restore()
        }
        cv.restore()
        p.shader = waterShader; cv.drawRect(0f, waterTop, w, h, p); p.shader = null
        // Light glinting on the ripples
        val drift = t * 18 * u
        for (s in shimmer) {
            val a = 0.5f + 0.5f * sin(t * 1.9f + s[3])
            if (a < 0.25f) continue
            val x = wrap(s[0] - drift, w)
            p.color = 0xFFFFD08A.toInt(); p.alpha = (a * 110).toInt()
            cv.drawRect(x, s[1], x + s[2], s[1] + 1.6f * u, p)
        }
        p.alpha = 255
    }

    /** Every 50 seconds a plane drifts across, high up, lights blinking. */
    private fun drawPlane(cv: Canvas, t: Float) {
        val cyc = t % 50f
        if (cyc > 32f) return
        val k = cyc / 32f
        val x = w + 60 * u - k * (w + 120 * u)
        val y = h * 0.27f - k * h * 0.05f
        if (t % 1.1f < 0.09f) drawGlow(cv, glowWhite, x, y, 14 * u, 255)
        drawGlow(cv, glowRed, x + 6 * u, y + 2 * u, 7 * u, if (t % 1.0f < 0.5f) 230 else 80)
        p.color = 0xCCFFFFFF.toInt(); cv.drawCircle(x - 3 * u, y + 1 * u, 1.3f * u, p)
    }

    /** About once a minute, a shooting star. */
    private fun drawShootingStar(cv: Canvas, t: Float) {
        val n = (t / 37f).toInt()
        val cyc = t - n * 37f
        if (cyc > 0.9f || t < 5f) return
        val rr = Random(n * 7919)
        val sx = w * (0.35f + rr.nextFloat() * 0.5f); val sy = h * (0.05f + rr.nextFloat() * 0.2f)
        val k = cyc / 0.9f
        val hx = sx - k * 380 * u; val hy = sy + k * 150 * u
        val tail = 140 * u
        p.shader = LinearGradient(hx, hy, hx + tail, hy - tail * 0.4f, 0xFFFFFFFF.toInt(), 0x00FFFFFF, Shader.TileMode.CLAMP)
        p.strokeWidth = 2f * u; p.alpha = ((1f - k) * 255).toInt()
        cv.drawLine(hx, hy, hx + tail, hy - tail * 0.4f, p)
        p.shader = null; p.alpha = 255
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        layers.forEach { it.bmp.recycle() }; layers.clear()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (layers.isEmpty() && width > 0) build(width, height)
    }
}
