package com.clauded.firehome

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderEffect
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * FireHome's design system. One place for spacing, type, colour and motion, so every screen
 * stays consistent. Sizes are in dp/sp for a 1920×1080 TV (960×540 dp).
 */
object D {
    // Layout: a generous "safe area" like TV platforms use, on an 8 dp grid
    const val MARGIN_X = 64
    const val MARGIN_TOP = 48
    const val MARGIN_BOTTOM = 56

    // Colour: white text on photography, three levels of emphasis
    const val TEXT_1 = 0xFFFFFFFF.toInt()
    const val TEXT_2 = 0xB8FFFFFF.toInt()
    const val TEXT_3 = 0x80FFFFFF.toInt()
    const val GLASS = 0x24FFFFFF
    const val GLASS_STROKE = 0x1FFFFFFF

    // Motion: one easing curve and two durations everywhere
    val EASE = PathInterpolator(0.2f, 0f, 0f, 1f)
    const val FAST = 160L
    const val SLOW = 320L

    fun dp(c: Context, v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, c.resources.displayMetrics)
    fun dp(c: Context, v: Int) = dp(c, v.toFloat()).toInt()

    fun text(c: Context, s: String, sp: Float, color: Int, weight: String = "Regular",
             tracking: Float = 0f, caps: Boolean = false) = TextView(c).apply {
        text = s; textSize = sp; setTextColor(color); typeface = Fonts.get(c, weight)
        letterSpacing = tracking; isAllCaps = caps; includeFontPadding = false
        setShadowLayer(dp(c, 12f), 0f, dp(c, 1f), 0x40000000)
    }

    fun glass(c: Context, radiusDp: Float) = GradientDrawable().apply {
        setColor(GLASS); cornerRadius = dp(c, radiusDp); setStroke(dp(c, 1), GLASS_STROKE)
    }
}

/** Whatever photo is on screen, shared so the All Apps screen can show the same one, blurred. */
object Backdrop {
    @Volatile var bitmap: Bitmap? = null
    @Volatile var credit: String = ""
}

/** Picks an app's brand colour from its icon, for tiles that only have a square icon. */
object IconColor {
    /** The average of the icon's clearly coloured pixels, or null if it's mostly white/grey/black. */
    fun of(d: Drawable): Int? {
        if (d is DotsDrawable) return null
        return try {
            val n = 32
            val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
            val copy = d.constantState?.newDrawable()?.mutate() ?: d
            copy.setBounds(0, 0, n, n); copy.draw(Canvas(bmp))
            var r = 0L; var g = 0L; var b = 0L; var colored = 0; var opaque = 0
            val hsv = FloatArray(3)
            for (y in 0 until n) for (x in 0 until n) {
                val px = bmp.getPixel(x, y)
                if (Color.alpha(px) < 200) continue
                opaque++
                Color.colorToHSV(px, hsv)
                if (hsv[1] > 0.35f && hsv[2] > 0.25f) { r += Color.red(px); g += Color.green(px); b += Color.blue(px); colored++ }
            }
            if (opaque == 0 || colored < opaque * 0.25f) null
            else Color.rgb((r / colored).toInt(), (g / colored).toInt(), (b / colored).toInt())
        } catch (e: Exception) { null }
    }

    /** Lighter (amount > 0) or darker (amount < 0) version of a colour. */
    fun shade(color: Int, amount: Float): Int {
        val f = { v: Int -> (if (amount >= 0) v + (255 - v) * amount else v * (1 + amount)).toInt().coerceIn(0, 255) }
        return Color.rgb(f(Color.red(color)), f(Color.green(color)), f(Color.blue(color)))
    }
}

/** Nine dots: the "All Apps" symbol. Drawn in code so it stays crisp at any size. */
class DotsDrawable(private val color: Int = 0xE6FFFFFF.toInt()) : Drawable() {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = this@DotsDrawable.color }
    override fun draw(canvas: Canvas) {
        val b = bounds; val inset = b.width() * 0.18f; val step = (b.width() - 2 * inset) / 2f; val r = b.width() * 0.07f
        for (i in 0..2) for (j in 0..2) canvas.drawCircle(b.left + inset + step * i, b.top + inset + step * j, r, p)
    }
    override fun setAlpha(alpha: Int) { p.alpha = alpha }
    override fun setColorFilter(cf: ColorFilter?) { p.colorFilter = cf }
    @Deprecated("Deprecated in Java") override fun getOpacity() = PixelFormat.TRANSLUCENT
    override fun getIntrinsicWidth() = 64
    override fun getIntrinsicHeight() = 64
}

/**
 * An app tile: a 16:9 card with the app's TV artwork (or its icon on frosted glass), and its
 * name underneath, always visible. The whole tile takes focus, so scrolling always reveals the
 * name too. Focused: the card grows, lifts, tilts in from the direction you moved and catches
 * a soft highlight; the name brightens.
 */
class TileView(c: Context, val label: String, banner: Drawable?, icon: Drawable?, widthDp: Int,
               private val onClick: () -> Unit, private val onLongPress: (() -> Unit)? = null) : LinearLayout(c) {
    private val w = D.dp(c, widthDp)
    private val h = w * 9 / 16
    private val card = FrameLayout(c)
    private val shine = View(c)
    private val name: TextView

    init {
        orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        clipChildren = false; clipToPadding = false
        isFocusable = true; isClickable = true; contentDescription = label
        val radius = D.dp(c, 12f)

        card.apply {
            clipToOutline = true; elevation = D.dp(c, 2f)
            cameraDistance = 14000f * c.resources.displayMetrics.density
        }
        if (banner != null) {
            card.background = GradientDrawable().apply { setColor(0xFF1C1C1E.toInt()); cornerRadius = radius }
            card.addView(ImageView(c).apply { setImageDrawable(banner); scaleType = ImageView.ScaleType.CENTER_CROP },
                FrameLayout.LayoutParams(-1, -1))
        } else if (icon != null) {
            // Square icon only: give the card the app's own colour and show the icon large,
            // with rounded corners, so it reads like a proper app tile.
            val brand = IconColor.of(icon)
            card.background = if (brand != null)
                GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(IconColor.shade(brand, 0.10f), IconColor.shade(brand, -0.38f)))
                    .apply { cornerRadius = radius }
            else GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xF2323236.toInt(), 0xF21E1E21.toInt()))
                .apply { cornerRadius = radius; setStroke(D.dp(c, 1), 0x26FFFFFF) }
            val s = (h * (if (icon is DotsDrawable) 0.40f else 0.56f)).toInt()
            card.addView(ImageView(c).apply {
                setImageDrawable(icon); scaleType = ImageView.ScaleType.FIT_CENTER
                if (icon !is DotsDrawable) {
                    background = GradientDrawable().apply { setColor(0x00000000); cornerRadius = s * 0.22f }
                    clipToOutline = true; elevation = D.dp(c, 3f)
                }
            }, FrameLayout.LayoutParams(s, s, Gravity.CENTER))
        } else {
            // App not installed yet: its name, and a hint that OK opens the Appstore
            card.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(0xCC2A2A2E.toInt(), 0xCC1A1A1D.toInt()))
                .apply { cornerRadius = radius; setStroke(D.dp(c, 1), 0x26FFFFFF) }
            card.addView(LinearLayout(c).apply {
                orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                addView(D.text(c, label, 16f, D.TEXT_1, "SemiBold").apply { setShadowLayer(0f, 0f, 0f, 0) })
                addView(D.text(c, "Get in Appstore", 10f, D.TEXT_3, "Medium", tracking = 0.04f)
                    .apply { setShadowLayer(0f, 0f, 0f, 0); setPadding(0, D.dp(c, 6), 0, 0) })
            }, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
        }
        shine.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(0x00FFFFFF, 0x40FFFFFF, 0x00FFFFFF))
        shine.rotation = 18f; shine.alpha = 0f
        card.addView(shine, FrameLayout.LayoutParams(w / 3, h * 2, Gravity.CENTER_VERTICAL))
        addView(card, LayoutParams(w, h))

        name = D.text(c, label, 12f, D.TEXT_2, "Medium").apply {
            gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }
        addView(name, LayoutParams(w + D.dp(c, 8), -2).apply { topMargin = D.dp(c, 10) })

        setOnFocusChangeListener { _, f -> animateFocus(f) }
        setOnClickListener {
            card.animate().scaleX(1.04f).scaleY(1.04f).setDuration(90).withEndAction {
                card.animate().scaleX(1.1f).scaleY(1.1f).setDuration(D.FAST).start(); onClick()
            }.start()
        }
        if (onLongPress != null) setOnLongClickListener { onLongPress.invoke(); true }
    }

    private fun animateFocus(f: Boolean) {
        if (f) {
            card.rotationY = -LastMove.dx * 6f; card.rotationX = LastMove.dy * 5f
            card.animate().scaleX(1.1f).scaleY(1.1f).rotationX(0f).rotationY(0f)
                .translationZ(D.dp(context, 18f)).setInterpolator(D.EASE).setDuration(D.SLOW).start()
            shine.translationX = -w.toFloat(); shine.alpha = 1f
            shine.animate().translationX(w.toFloat()).setStartDelay(80).setDuration(700).setInterpolator(D.EASE)
                .withEndAction { shine.alpha = 0f }.start()
            name.setTextColor(D.TEXT_1)
            name.animate().translationY(D.dp(context, 6f)).setInterpolator(D.EASE).setDuration(D.SLOW).start()
        } else {
            card.animate().scaleX(1f).scaleY(1f).rotationX(0f).rotationY(0f).translationZ(0f)
                .setInterpolator(D.EASE).setDuration(D.FAST).start()
            name.setTextColor(D.TEXT_2)
            name.animate().translationY(0f).setInterpolator(D.EASE).setDuration(D.FAST).start()
        }
    }

    /** Picked up for moving: a touch bigger, with a white outline. */
    fun setLifted(on: Boolean) {
        card.foreground = if (on) GradientDrawable().apply {
            setColor(0); cornerRadius = D.dp(context, 12f); setStroke(D.dp(context, 3), Color.WHITE)
        } else null
        val sc = if (on) 1.16f else if (isFocused) 1.1f else 1f
        card.animate().scaleX(sc).scaleY(sc).setInterpolator(D.EASE).setDuration(D.FAST).start()
    }

    /** For design previews: show the focused look without animating. */
    fun showFocusedStatic() {
        card.scaleX = 1.1f; card.scaleY = 1.1f; card.translationZ = D.dp(context, 18f)
        name.setTextColor(D.TEXT_1); name.translationY = D.dp(context, 6f)
    }
}

/** A text button in a frosted capsule. Focused, it turns solid white with dark text. */
class PillButton(c: Context, label: String, onClick: () -> Unit) : FrameLayout(c) {
    private val t = D.text(c, label, 13f, D.TEXT_1, "Medium").apply { setShadowLayer(0f, 0f, 0f, 0) }
    private val idleBg = D.glass(c, 100f)
    private val focusBg = GradientDrawable().apply { setColor(Color.WHITE); cornerRadius = D.dp(c, 100f) }
    init {
        isFocusable = true; isClickable = true; contentDescription = label
        background = idleBg
        setPadding(D.dp(c, 20), D.dp(c, 9), D.dp(c, 20), D.dp(c, 9))
        addView(t)
        setOnFocusChangeListener { _, f -> setFocusedLook(f) }
        setOnClickListener { onClick() }
    }
    fun setFocusedLook(f: Boolean) {
        background = if (f) focusBg else idleBg
        t.setTextColor(if (f) 0xFF111111.toInt() else D.TEXT_1)
        animate().scaleX(if (f) 1.06f else 1f).scaleY(if (f) 1.06f else 1f).setInterpolator(D.EASE).setDuration(D.FAST).start()
    }
}

/**
 * A small menu over a dimmed screen (hold OK on an app). Back closes it. While it's open nothing
 * behind it can take focus.
 */
class ActionSheet(c: Context) : FrameLayout(c) {
    private val column = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        background = GradientDrawable().apply { setColor(0xF51C1C1E.toInt()); cornerRadius = D.dp(c, 24f); setStroke(D.dp(c, 1), 0x1FFFFFFF) }
        setPadding(D.dp(c, 28), D.dp(c, 26), D.dp(c, 28), D.dp(c, 18))
    }
    private var behind: ViewGroup? = null
    private var returnFocus: View? = null
    val isShowing get() = visibility == VISIBLE

    init {
        setBackgroundColor(0xC7000000.toInt()); visibility = GONE; isClickable = true
        translationZ = D.dp(c, 200f)       // above the raised, focused tiles
        addView(column, LayoutParams(-2, -2, Gravity.CENTER))
    }

    fun show(behind: ViewGroup, title: String, options: List<Pair<String, () -> Unit>>) {
        this.behind = behind; returnFocus = behind.findFocus()
        behind.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        column.removeAllViews()
        column.addView(D.text(context, title, 20f, D.TEXT_1, "SemiBold"),
            LinearLayout.LayoutParams(-2, -2).apply { bottomMargin = D.dp(context, 22) })
        val pills = options.map { (label, action) -> PillButton(context, label) { hide(); action() } }
        for (p in pills) column.addView(p, LinearLayout.LayoutParams(D.dp(context, 240), -2).apply { bottomMargin = D.dp(context, 10) })
        for (p in pills) (p.getChildAt(0) as TextView).apply { gravity = Gravity.CENTER; layoutParams = LayoutParams(-1, -2) }
        alpha = 0f; visibility = VISIBLE
        animate().alpha(1f).setInterpolator(D.EASE).setDuration(D.FAST).start()
        pills.firstOrNull()?.requestFocus()
    }

    fun hide(restoreFocus: Boolean = true) {
        if (!isShowing) return
        visibility = GONE
        behind?.descendantFocusability = ViewGroup.FOCUS_AFTER_DESCENDANTS
        if (restoreFocus) returnFocus?.requestFocus()
    }

    override fun dispatchKeyEvent(e: android.view.KeyEvent): Boolean {
        if (isShowing && e.keyCode == android.view.KeyEvent.KEYCODE_BACK) {
            if (e.action == android.view.KeyEvent.ACTION_UP) hide()
            return true
        }
        return super.dispatchKeyEvent(e)
    }
}

/** Two stacked photo layers that crossfade, with a gentle settle-in zoom. */
class PhotoBackdrop(c: Context) : FrameLayout(c) {
    private val a = ImageView(c).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = 0f }
    private val b = ImageView(c).apply { scaleType = ImageView.ScaleType.CENTER_CROP; alpha = 0f }
    private var front: ImageView? = null
    init { setBackgroundColor(0xFF0B0D12.toInt()); addView(a, LayoutParams(-1, -1)); addView(b, LayoutParams(-1, -1)) }

    fun show(bmp: Bitmap, animate: Boolean = true) {
        val next = if (front === a) b else a
        next.setImageBitmap(bmp)
        if (animate) {
            next.scaleX = 1.03f; next.scaleY = 1.03f
            next.animate().alpha(1f).scaleX(1f).scaleY(1f).setInterpolator(D.EASE).setDuration(1400).start()
            front?.animate()?.alpha(0f)?.setDuration(1400)?.start()
        } else { next.alpha = 1f; front?.alpha = 0f }
        front = next
    }

    fun setBlur(radiusDp: Float) {
        if (Build.VERSION.SDK_INT < 31) return
        val fx = if (radiusDp > 0) RenderEffect.createBlurEffect(D.dp(context, radiusDp), D.dp(context, radiusDp), Shader.TileMode.CLAMP) else null
        a.setRenderEffect(fx); b.setRenderEffect(fx)
    }
}

/**
 * The home screen. Photo full-bleed; the time and a single line of details small in the top
 * left; eight tiles (your seven most recent apps, then All Apps) in two rows at the bottom.
 */
class HomeView(c: Context) : FrameLayout(c) {
    val backdrop = PhotoBackdrop(c)
    private val time = D.text(c, "", 36f, D.TEXT_1, "SemiBold", tracking = -0.02f)
    private val meta = D.text(c, "", 11f, D.TEXT_2, "Medium", tracking = 0.14f, caps = true)
    private val playing = D.text(c, "", 12f, D.TEXT_1, "Medium").apply {
        background = D.glass(c, 100f); setPadding(D.dp(c, 16), D.dp(c, 8), D.dp(c, 16), D.dp(c, 8))
        maxLines = 1; ellipsize = TextUtils.TruncateAt.END; maxWidth = D.dp(c, 320); visibility = GONE
        setShadowLayer(0f, 0f, 0f, 0)
    }
    private val credit = D.text(c, "", 10f, D.TEXT_3, "Regular").apply { gravity = Gravity.END; maxLines = 2 }
    val grid = GridLayout(c).apply { columnCount = COLS; clipChildren = false; clipToPadding = false }
    private val hint = D.text(c, "", 13f, D.TEXT_1, "Medium").apply {
        background = D.glass(c, 100f); setPadding(D.dp(c, 20), D.dp(c, 10), D.dp(c, 20), D.dp(c, 10))
        setShadowLayer(0f, 0f, 0f, 0); visibility = GONE
    }

    init {
        clipChildren = false
        addView(backdrop, LayoutParams(-1, -1))
        // Scrims: just enough darkness for legibility, top-left and bottom, the photo stays the hero
        addView(View(c).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0x8C000000.toInt(), 0x00000000, 0x00000000))
        }, LayoutParams(-1, -1))
        addView(View(c).apply {
            background = GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
                intArrayOf(0xE6000000.toInt(), 0xB3000000.toInt(), 0x59000000, 0x00000000))
        }, LayoutParams(-1, D.dp(c, 360), Gravity.BOTTOM))

        addView(LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL
            addView(time)
            addView(meta, LinearLayout.LayoutParams(-2, -2).apply { topMargin = D.dp(c, 8) })
            addView(playing, LinearLayout.LayoutParams(-2, -2).apply { topMargin = D.dp(c, 18) })
        }, LayoutParams(-2, -2).apply { leftMargin = D.dp(c, D.MARGIN_X); topMargin = D.dp(c, D.MARGIN_TOP) })

        // Photo credit, quietly top-right
        addView(credit, LayoutParams(D.dp(c, 220), -2, Gravity.END).apply {
            rightMargin = D.dp(c, D.MARGIN_X); topMargin = D.dp(c, D.MARGIN_TOP + 4)
        })

        addView(grid, LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = D.dp(c, D.MARGIN_BOTTOM - 16)
        })
        addView(hint, LayoutParams(-2, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = D.dp(c, D.MARGIN_TOP + 4) })
    }

    /** A short instruction centred at the top (moving an app, the exit countdown). Null hides it. */
    fun setHint(text: String?) {
        if (text == null) { hint.animate().alpha(0f).setDuration(D.FAST).withEndAction { hint.visibility = GONE }.start(); return }
        hint.text = text
        if (hint.visibility != VISIBLE) { hint.alpha = 0f; hint.visibility = VISIBLE }
        hint.animate().alpha(1f).setDuration(D.FAST).start()
    }

    /** Columns in use: 4, or 5 when that keeps everything to two full rows. */
    var cols = COLS
        private set

    /** Lays out the tiles; the last one (All Apps) always lands in the bottom-right corner. */
    fun setTiles(tiles: List<TileView>) {
        grid.removeAllViews()
        val n = tiles.size
        cols = if (n in 9..10) 5 else COLS
        grid.columnCount = cols
        val rows = (n + cols - 1) / cols
        val spacers = rows * cols - n
        fun lp() = GridLayout.LayoutParams().apply {
            width = ViewGroup.LayoutParams.WRAP_CONTENT; height = ViewGroup.LayoutParams.WRAP_CONTENT
            // Equal space on both sides of every tile, so the grid sits exactly centred
            setMargins(D.dp(context, (GAP - 8) / 2), D.dp(context, 22), D.dp(context, (GAP - 8) / 2), D.dp(context, 0))
        }
        for ((i, t) in tiles.withIndex()) {
            if (i == n - 1) repeat(spacers) {
                grid.addView(View(context), lp().apply { width = D.dp(context, TILE_DP); height = 1 })
            }
            grid.addView(t, lp())
        }
    }

    fun setClock(timeText: String, metaText: String) { time.text = timeText; meta.text = metaText }
    fun setPlaying(text: String?) { playing.visibility = if (text == null) GONE else VISIBLE; playing.text = text ?: "" }
    fun setCredit(text: String) { credit.text = text }

    companion object { const val COLS = 4; const val TILE_DP = 148; const val GAP = 20 }
}

/** Every app, on the same photo blurred and dimmed. Utilities sit as capsules top-right. */
class AllAppsView(c: Context) : FrameLayout(c) {
    val backdrop = PhotoBackdrop(c).apply { setBlur(40f) }
    val pills = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
    val grid = GridLayout(c).apply { columnCount = COLS; clipChildren = false; clipToPadding = false }
    val scroll = ScrollView(c)

    init {
        addView(backdrop, LayoutParams(-1, -1))
        addView(View(c).apply { setBackgroundColor(0xB3000000.toInt()) }, LayoutParams(-1, -1))

        val header = FrameLayout(c).apply {
            addView(D.text(c, "All Apps", 22f, D.TEXT_1, "SemiBold", tracking = -0.01f), LayoutParams(-2, -2, Gravity.CENTER_VERTICAL))
            addView(pills, LayoutParams(-2, -2, Gravity.END or Gravity.CENTER_VERTICAL))
        }
        val content = LinearLayout(c).apply {
            orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false
            setPadding(D.dp(c, D.MARGIN_X), D.dp(c, D.MARGIN_TOP), D.dp(c, D.MARGIN_X), D.dp(c, 64))
            addView(header, LinearLayout.LayoutParams(-1, -2))
            addView(grid, LinearLayout.LayoutParams(-2, -2).apply { topMargin = D.dp(c, 20); leftMargin = -D.dp(c, 8) })
        }
        scroll.apply {
            isVerticalScrollBarEnabled = false; clipChildren = false; clipToPadding = false
            isVerticalFadingEdgeEnabled = true; setFadingEdgeLength(D.dp(c, 48)); addView(content)
        }
        addView(scroll, LayoutParams(-1, -1))
    }

    fun addPill(p: PillButton) = pills.addView(p, LinearLayout.LayoutParams(-2, -2).apply { leftMargin = D.dp(context, 12) })

    fun setTiles(tiles: List<TileView>) {
        grid.removeAllViews()
        for (t in tiles) grid.addView(t, GridLayout.LayoutParams().apply {
            width = ViewGroup.LayoutParams.WRAP_CONTENT; height = ViewGroup.LayoutParams.WRAP_CONTENT
            setMargins(D.dp(context, 4), D.dp(context, 16), D.dp(context, 4 + GAP - 8), D.dp(context, 4))
        })
    }

    companion object { const val COLS = 6; const val TILE_DP = 114; const val GAP = 16 }
}
