package app.vaitentar

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.text.NumberFormat
import java.util.Locale

object Ui {
    val BG = Color.BLACK
    val FG = Color.WHITE
    val MUTED = Color.parseColor("#D0D0D0")
    val ACCENT = Color.parseColor("#FFD600")       // yellow: primary buttons, hits
    val GREEN = Color.parseColor("#006B3C")        // ball green (white text: 6.9:1)
    val BAR = Color.parseColor("#4CE08A")
    val CARD = Color.parseColor("#161616")
    val EDGE = Color.parseColor("#8A8A8A")
    val FOCUS = Color.parseColor("#00E5FF")        // cyan ring: D-pad focus

    val ptBR = Locale("pt", "BR")
    private val intFmt = NumberFormat.getIntegerInstance(ptBR)
    private val moneyFmt = NumberFormat.getCurrencyInstance(ptBR)
    fun int(n: Long) = intFmt.format(n)
    fun int(n: Int) = intFmt.format(n.toLong())
    fun money(v: Double): String = moneyFmt.format(v).replace('\u00a0', ' ')
    fun moneyCents(c: Long): String = money(c / 100.0)
    fun pct(v: Double, digits: Int = 1) = String.format(ptBR, "%.${digits}f%%", v)
    fun oneIn(x: Long) = "1 em ${int(x)}"
    /** "1 em 154.518" or, for chances better than 1 in 10, one decimal ("1 em 3,9"). */
    fun oneInText(x: Double): String = if (x >= 10) "1 em ${int(Math.round(x))}" else "1 em " + String.format(ptBR, "%.1f", x)
    fun moneyShort(v: Double): String = when {
        v >= 1_000_000_000 -> "R$\u00a0" + String.format(ptBR, "%.1f", v / 1e9).removeSuffix(",0") + "\u00a0bi"
        v >= 1_000_000 -> "R$\u00a0" + String.format(ptBR, "%.1f", v / 1e6).removeSuffix(",0") + "\u00a0mi"
        else -> money(v)
    }

    val scaleNames = listOf("Normal", "Grande", "Muito grande", "Enorme")
    // 1.2: every step ~12% smaller than 1.1 (was 1.0 / 1.25 / 1.55 / 1.9); 1.3: smallest step 0.78. The saved level index keeps its meaning
    private val scales = floatArrayOf(0.78f, 1.10f, 1.35f, 1.65f)
    var level = 1
    var isTv = false
    var density = 1f
    var screenWidthDp = 360

    fun init(c: Context) {
        val um = c.getSystemService(Context.UI_MODE_SERVICE) as UiModeManager
        isTv = um.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION
        val p = c.getSharedPreferences("vt_ui", Context.MODE_PRIVATE)
        level = p.getInt("level", if (isTv) 1 else 1).coerceIn(0, scales.size - 1)
        refresh(c)
    }

    fun refresh(c: Context) {
        density = c.resources.displayMetrics.density
        screenWidthDp = (c.resources.displayMetrics.widthPixels / density).toInt()
    }

    fun cycleLevel(c: Context) {
        level = (level + 1) % scales.size
        c.getSharedPreferences("vt_ui", Context.MODE_PRIVATE).edit().putInt("level", level).apply()
    }

    val scale get() = scales[level]
    fun dp(v: Float): Int = (v * density + 0.5f).toInt()
    fun dp(v: Int): Int = dp(v.toFloat())
    /** dp that grows (gently) with the text size setting: touch targets follow the text. */
    fun sdp(v: Float): Int = dp(v * maxOf(0.95f, 1f + (scale - 1f) * 0.6f)) // never below 95%: touch targets stay >= 48dp even at the smallest text

    fun focusDrawable(fill: Int, stroke: Int, radiusDp: Float, strokeDp: Float = 2f): StateListDrawable {
        fun shape(f: Int, s: Int, w: Float) = GradientDrawable().apply {
            setColor(f); cornerRadius = dp(radiusDp).toFloat(); setStroke(dp(w), s)
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), shape(fill, FOCUS, 5f))
            addState(intArrayOf(android.R.attr.state_pressed), shape(fill, FOCUS, 3f))
            addState(intArrayOf(), shape(fill, stroke, strokeDp))
        }
    }

    fun text(c: Context, s: CharSequence, sizeSp: Float = 20f, color: Int = FG, bold: Boolean = false): TextView = TextView(c).apply {
        text = s
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp * scale)
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(0f, 1.1f)
        hyphenationFrequency = android.text.Layout.HYPHENATION_FREQUENCY_NONE
    }

    fun title(c: Context, s: String) = text(c, s, 26f, FG, true).apply {
        setPadding(0, dp(16), 0, dp(6)); accessibilityHeading(this)
    }

    fun accessibilityHeading(v: View) { androidx.core.view.ViewCompat.setAccessibilityHeading(v, true) }

    fun button(c: Context, label: String, primary: Boolean = false, sizeSp: Float = 22f, onClick: () -> Unit): Button = Button(c).apply {
        text = label
        isAllCaps = false
        stateListAnimator = null
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp * scale)
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(if (primary) Color.BLACK else FG)
        background = focusDrawable(if (primary) ACCENT else Color.parseColor("#2C2C2C"), if (primary) FG else EDGE, 14f, 2f)
        minHeight = sdp(64f); minimumHeight = sdp(64f); minWidth = sdp(64f); minimumWidth = sdp(64f)
        setPadding(dp(18), dp(10), dp(18), dp(10))
        isFocusable = true
        setOnClickListener { onClick() }
    }

    fun card(c: Context, focusable: Boolean = true, desc: String? = null): LinearLayout = LinearLayout(c).apply {
        orientation = LinearLayout.VERTICAL
        background = focusDrawable(CARD, EDGE, 14f, 2f)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        isFocusable = focusable
        if (desc != null) contentDescription = desc
        layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) }
    }

    fun lp(w: Int = -1, h: Int = -2, top: Int = 0, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight).apply { topMargin = dp(top) }

    enum class BallStyle { NORMAL, HIT, MISS, PICK, FREE }

    fun ball(c: Context, n: Int, sizeDp: Float, style: BallStyle = BallStyle.NORMAL): TextView = TextView(c).apply {
        text = n.toString().padStart(2, '0')
        gravity = Gravity.CENTER
        val px = dp(sizeDp)
        layoutParams = ViewGroup.MarginLayoutParams(px, px).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) }
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px * 0.42f)
        setTypeface(typeface, Typeface.BOLD)
        includeFontPadding = false
        val (fill, stroke, tc) = when (style) {
            BallStyle.NORMAL -> Triple(Lotteries.current.color, FG, FG)
            BallStyle.HIT -> Triple(ACCENT, FG, Color.BLACK)
            BallStyle.MISS -> Triple(Color.parseColor("#2A2A2A"), Color.parseColor("#9A9A9A"), Color.parseColor("#E0E0E0"))
            BallStyle.PICK -> Triple(ACCENT, FG, Color.BLACK)
            BallStyle.FREE -> Triple(Color.parseColor("#1E1E1E"), EDGE, FG)
        }
        setTextColor(tc)
        val oval = { f: Int, s: Int, w: Float -> GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(f); setStroke(dp(w), s) } }
        background = StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), oval(fill, FOCUS, 5f))
            addState(intArrayOf(), oval(fill, stroke, if (style == BallStyle.HIT || style == BallStyle.PICK) 4f else 2f))
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    /** A wrapping row of balls. `hits` highlights those numbers. */
    fun balls(c: Context, nums: IntArray, sizeDp: Float, hits: Set<Int>? = null): FlowLayout = FlowLayout(c).apply {
        nums.forEach { n ->
            val st = when { hits == null -> BallStyle.NORMAL; n in hits -> BallStyle.HIT; else -> BallStyle.MISS }
            addView(ball(c, n, sizeDp, st))
        }
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    fun ballsSize(): Float = 48f * (1f + (scale - 1f) * 0.5f)

    fun spoken(nums: IntArray) = nums.joinToString(", ")

    fun stepper(c: Context, label: String, value: Int, min: Int, max: Int, unit: String, onChange: (Int) -> Unit): View {
        val box = card(c, focusable = false)
        box.addView(text(c, label, 20f, MUTED))
        val row = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val minus = button(c, "−", false, 30f) { if (value > min) onChange(value - 1) }.apply {
            contentDescription = "Diminuir. $label"; tag = "minus:$label"; isEnabled = value > min
        }
        val v = text(c, value.toString(), 38f, ACCENT, true).apply {
            gravity = Gravity.CENTER; contentDescription = "$value $unit"
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        val plus = button(c, "+", false, 30f) { if (value < max) onChange(value + 1) }.apply {
            contentDescription = "Aumentar. $label"; tag = "plus:$label"; isEnabled = value < max
        }
        row.addView(minus, lp(sdp(72f), -2))
        row.addView(v, lp(0, -2, 0, 1f))
        row.addView(plus, lp(sdp(72f), -2))
        box.addView(row, lp(-1, -2, 6))
        return box
    }

    /** Big on/off row, announced by TalkBack as a switch. */
    fun toggle(c: Context, label: String, hint: String, on: Boolean, onToggle: (Boolean) -> Unit): View {
        val row = card(c, focusable = true)
        row.isClickable = true
        val top = LinearLayout(c).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        top.addView(text(c, label, 22f, FG, true), lp(0, -2, 0, 1f))
        val st = text(c, if (on) "LIGADO" else "DESLIGADO", 20f, if (on) Color.BLACK else FG, true).apply {
            setPadding(dp(14), dp(6), dp(14), dp(6))
            background = GradientDrawable().apply { cornerRadius = dp(10f).toFloat(); setColor(if (on) ACCENT else Color.parseColor("#2C2C2C")); setStroke(dp(2f), FG) }
        }
        top.addView(st)
        row.addView(top)
        row.addView(text(c, hint, 18f, MUTED))
        row.contentDescription = "$label. $hint"
        row.accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = "android.widget.Switch"
                info.isCheckable = true
                info.isChecked = on
                androidx.core.view.accessibility.AccessibilityNodeInfoCompat.wrap(info).stateDescription = if (on) "ligado" else "desligado"
            }
        }
        row.setOnClickListener { onToggle(!on) }
        return row
    }
}

/** Minimal wrapping layout for balls. */
class FlowLayout(c: Context) : ViewGroup(c) {
    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val maxW = MeasureSpec.getSize(wSpec)
        var x = 0; var y = 0; var rowH = 0; var used = 0
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            measureChild(v, MeasureSpec.UNSPECIFIED, MeasureSpec.UNSPECIFIED)
            val lp = v.layoutParams as MarginLayoutParams
            val w = v.measuredWidth + lp.leftMargin + lp.rightMargin
            val h = v.measuredHeight + lp.topMargin + lp.bottomMargin
            if (x + w > maxW && x > 0) { x = 0; y += rowH; rowH = 0 }
            x += w; rowH = maxOf(rowH, h); used = maxOf(used, x)
        }
        setMeasuredDimension(if (MeasureSpec.getMode(wSpec) == MeasureSpec.EXACTLY) maxW else used, y + rowH)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val maxW = r - l
        var x = 0; var y = 0; var rowH = 0
        for (i in 0 until childCount) {
            val v = getChildAt(i)
            val lp = v.layoutParams as MarginLayoutParams
            val w = v.measuredWidth + lp.leftMargin + lp.rightMargin
            val h = v.measuredHeight + lp.topMargin + lp.bottomMargin
            if (x + w > maxW && x > 0) { x = 0; y += rowH; rowH = 0 }
            v.layout(x + lp.leftMargin, y + lp.topMargin, x + lp.leftMargin + v.measuredWidth, y + lp.topMargin + v.measuredHeight)
            x += w; rowH = maxOf(rowH, h)
        }
    }

    override fun generateLayoutParams(attrs: android.util.AttributeSet?) = MarginLayoutParams(context, attrs)
    override fun generateDefaultLayoutParams() = MarginLayoutParams(-2, -2)
    override fun generateLayoutParams(p: LayoutParams?) = MarginLayoutParams(p)
    override fun checkLayoutParams(p: LayoutParams?) = p is MarginLayoutParams
}

/** Horizontal bar: filled share + optional white tick (expected value). */
class BarView(c: Context, private val frac: Float, private val expected: Float = -1f) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    init { importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO }
    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(MeasureSpec.getSize(w), Ui.sdp(22f))
    override fun onDraw(cv: Canvas) {
        val r = height / 2f
        p.color = Color.parseColor("#333333"); cv.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), r, r, p)
        p.color = Ui.BAR
        val fw = (width * frac.coerceIn(0f, 1f)).coerceAtLeast(if (frac > 0f) height.toFloat() else 0f)
        if (fw > 0) cv.drawRoundRect(0f, 0f, fw, height.toFloat(), r, r, p)
        if (expected >= 0f) {
            val x = width * expected.coerceIn(0f, 1f)
            p.color = Color.WHITE; cv.drawRect(x - Ui.dp(2f), 0f, x + Ui.dp(2f), height.toFloat(), p)
            p.color = Color.BLACK; p.style = Paint.Style.STROKE; p.strokeWidth = Ui.dp(1f).toFloat()
            cv.drawRect(x - Ui.dp(2f), 0f, x + Ui.dp(2f), height.toFloat(), p); p.style = Paint.Style.FILL
        }
    }
}
