package com.clauded.firehome

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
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

    /**
     * An app icon in the style of a modern TV home screen: a rounded card that lifts, grows and
     * tilts in from the direction you moved when focused, with a soft shine sweeping across it.
     * The app's name shows underneath only while it's focused.
     *
     * Uses the app's own TV banner when it has one; otherwise a tinted card with a symbol or name.
     */
    fun appIcon(label: String, color: Int, banner: Drawable?, widthDp: Int = 200, glyph: String? = null,
                nameBelow: Boolean = true, alwaysShowName: Boolean = false, onClick: () -> Unit): View {
        val w = dp(widthDp); val h = w * 3 / 5            // 5:3 like TV app icons
        val radius = dp(14).toFloat()

        val card = FrameLayout(c).apply {
            isFocusable = true; isClickable = true
            contentDescription = label
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(lighten(color, 0.18f), color)).apply { cornerRadius = radius }
            clipToOutline = true
            elevation = dp(4).toFloat()
            cameraDistance = 12000f * c.resources.displayMetrics.density
        }
        val hasBanner = banner != null && glyph == null && banner.intrinsicWidth > banner.intrinsicHeight
        when {
            hasBanner -> card.addView(ImageView(c).apply { setImageDrawable(banner); scaleType = ImageView.ScaleType.CENTER_CROP },
                FrameLayout.LayoutParams(-1, -1))
            glyph != null -> card.addView(text(glyph, 40f, Color.WHITE, shadow = false).apply { gravity = Gravity.CENTER },
                FrameLayout.LayoutParams(-1, -1))
            else -> {
                if (banner != null) card.addView(ImageView(c).apply { setImageDrawable(banner) },
                    FrameLayout.LayoutParams(h / 2, h / 2, Gravity.CENTER))
                else card.addView(text(label, 20f, Color.WHITE, bold = true, shadow = false).apply { gravity = Gravity.CENTER },
                    FrameLayout.LayoutParams(-1, -1))
            }
        }
        // Thin top highlight so cards read as glass-like panes
        card.addView(View(c).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0x22FFFFFF, 0x00FFFFFF))
        }, FrameLayout.LayoutParams(-1, h / 2))
        // Shine that sweeps across on focus
        val shine = View(c).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(0x00FFFFFF, 0x55FFFFFF, 0x00FFFFFF))
            rotation = 20f; alpha = 0f
        }
        card.addView(shine, FrameLayout.LayoutParams(w / 3, h * 2, Gravity.CENTER_VERTICAL))

        val restAlpha = if (alwaysShowName) 0.8f else 0f
        val name = text(label, if (alwaysShowName) 14f else 15f, Color.WHITE, bold = true).apply {
            gravity = Gravity.CENTER; alpha = restAlpha; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }

        card.setOnFocusChangeListener { v, focused ->
            if (focused) {
                // Tilt in from the side we came from, then settle
                v.rotationY = -LastMove.dx * 9f
                v.rotationX = LastMove.dy * 7f
                v.animate().scaleX(1.16f).scaleY(1.16f).rotationX(0f).rotationY(0f)
                    .translationZ(dp(22).toFloat()).setInterpolator(OvershootInterpolator(1.2f)).setDuration(260).start()
                shine.translationX = -w.toFloat(); shine.alpha = 1f
                shine.animate().translationX(w.toFloat()).setStartDelay(60).setDuration(650)
                    .setInterpolator(DecelerateInterpolator()).withEndAction { shine.alpha = 0f }.start()
                name.animate().alpha(1f).translationY(dp(6).toFloat()).setDuration(180).start()
            } else {
                v.animate().scaleX(1f).scaleY(1f).rotationX(0f).rotationY(0f).translationZ(0f)
                    .setInterpolator(DecelerateInterpolator()).setDuration(180).start()
                name.animate().alpha(restAlpha).translationY(0f).setDuration(120).start()
            }
        }
        card.setOnClickListener {
            card.animate().scaleX(1.08f).scaleY(1.08f).setDuration(80).withEndAction {
                card.animate().scaleX(1.16f).scaleY(1.16f).setDuration(120).start(); onClick()
            }.start()
        }

        return LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false
            gravity = Gravity.CENTER_HORIZONTAL
            addView(card, LinearLayout.LayoutParams(w, h))
            if (nameBelow) addView(name, LinearLayout.LayoutParams(w + dp(20), -2).apply { topMargin = dp(14) })
            layoutParams = LinearLayout.LayoutParams(if (nameBelow) w + dp(20) else w, -2)
        }
    }

    /** Buttons on the Setup screen: same card, with the label always written on it. */
    fun tile(label: String, color: Int, banner: Drawable?, widthDp: Int = 168, onClick: () -> Unit): View =
        appIcon(label, color, banner, widthDp, nameBelow = false, onClick = onClick)

    companion object {
        fun lighten(color: Int, f: Float): Int {
            val r = Color.red(color); val g = Color.green(color); val b = Color.blue(color)
            return Color.rgb((r + (255 - r) * f).toInt(), (g + (255 - g) * f).toInt(), (b + (255 - b) * f).toInt())
        }
    }
}
