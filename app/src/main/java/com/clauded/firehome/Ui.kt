package com.clauded.firehome

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView

/** Tiny helpers so the screens can be built in code without a pile of XML. */
class ui(private val c: Context) {
    fun dp(v: Int) = (v * c.resources.displayMetrics.density).toInt()

    fun text(s: String, sp: Float, color: Int, bold: Boolean = false, light: Boolean = false) = TextView(c).apply {
        text = s; textSize = sp; setTextColor(color)
        typeface = when {
            bold -> Typeface.create("sans-serif-medium", Typeface.NORMAL)
            light -> Typeface.create("sans-serif-light", Typeface.NORMAL)
            else -> Typeface.create("sans-serif", Typeface.NORMAL)
        }
        setShadowLayer(8f, 0f, 2f, 0x66000000)
    }

    fun rounded(color: Int, radiusDp: Int, strokeColor: Int = 0, strokeDp: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(radiusDp).toFloat()
        if (strokeDp > 0) setStroke(dp(strokeDp), strokeColor)
    }

    /**
     * A 16:9 app tile with a focus animation. Uses the app's real TV banner when there is one,
     * otherwise a coloured card with its name.
     */
    fun tile(label: String, color: Int, banner: Drawable?, widthDp: Int = 168, onClick: () -> Unit): View {
        val w = dp(widthDp); val h = w * 9 / 16
        val frame = FrameLayout(c).apply {
            isFocusable = true; isClickable = true
            background = rounded(color, 12)
            clipToOutline = true
            contentDescription = label
            layoutParams = FrameLayout.LayoutParams(w, h)
            elevation = dp(2).toFloat()
        }
        val hasBanner = banner != null && banner.intrinsicWidth > banner.intrinsicHeight
        if (hasBanner) {
            frame.addView(ImageView(c).apply { setImageDrawable(banner); scaleType = ImageView.ScaleType.CENTER_CROP },
                FrameLayout.LayoutParams(-1, -1))
        } else {
            if (banner != null) frame.addView(ImageView(c).apply { setImageDrawable(banner) },
                FrameLayout.LayoutParams(dp(44), dp(44), Gravity.CENTER).apply { bottomMargin = dp(14) })
            frame.addView(text(label, 17f, Color.WHITE, bold = true).apply { gravity = Gravity.CENTER },
                FrameLayout.LayoutParams(-2, -2, if (banner != null) Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL else Gravity.CENTER)
                    .apply { bottomMargin = dp(10) })
        }
        val ring = View(c).apply { background = rounded(0, 12, Color.WHITE, 3); visibility = View.INVISIBLE }
        frame.addView(ring, FrameLayout.LayoutParams(-1, -1))
        frame.setOnFocusChangeListener { v, f ->
            ring.visibility = if (f) View.VISIBLE else View.INVISIBLE
            v.animate().scaleX(if (f) 1.12f else 1f).scaleY(if (f) 1.12f else 1f)
                .translationZ(if (f) dp(12).toFloat() else 0f).setDuration(140).start()
        }
        frame.setOnClickListener { onClick() }
        return frame
    }
}
