package com.clauded.firehome

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.widget.TextView

/** Inter, a free typeface close to the clean look of TV home screens. Falls back to the system font. */
object Fonts {
    private val cache = HashMap<String, Typeface>()
    fun get(c: Context, weight: String): Typeface = cache.getOrPut(weight) {
        try { Typeface.createFromAsset(c.assets, "fonts/Inter-$weight.ttf") } catch (e: Exception) { Typeface.DEFAULT }
    }
}

/** Remembers which way the user last pressed, so a newly focused tile can tilt in from that side. */
object LastMove {
    @Volatile var dx = 0; @Volatile var dy = 0
    fun record(code: Int) {
        when (code) {
            KeyEvent.KEYCODE_DPAD_LEFT -> { dx = -1; dy = 0 }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { dx = 1; dy = 0 }
            KeyEvent.KEYCODE_DPAD_UP -> { dx = 0; dy = -1 }
            KeyEvent.KEYCODE_DPAD_DOWN -> { dx = 0; dy = 1 }
        }
    }
}

/** Tiny helpers so the screens can be built in code without a pile of XML. */
class ui(private val c: Context) {
    fun dp(v: Int) = (v * c.resources.displayMetrics.density).toInt()

    fun text(s: String, sp: Float, color: Int, bold: Boolean = false, light: Boolean = false, shadow: Boolean = true) = TextView(c).apply {
        text = s; textSize = sp; setTextColor(color)
        typeface = Fonts.get(c, when { bold -> "SemiBold"; light -> "Light"; else -> "Regular" })
        if (shadow) setShadowLayer(10f, 0f, 2f, 0x55000000)
    }

    fun rounded(color: Int, radiusDp: Int, strokeColor: Int = 0, strokeDp: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radiusDp).toFloat()
        if (strokeDp > 0) setStroke(dp(strokeDp), strokeColor)
    }

    companion object {
        fun lighten(color: Int, f: Float): Int {
            val r = Color.red(color); val g = Color.green(color); val b = Color.blue(color)
            return Color.rgb((r + (255 - r) * f).toInt(), (g + (255 - g) * f).toInt(), (b + (255 - b) * f).toInt())
        }
    }
}
