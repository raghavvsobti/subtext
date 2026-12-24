package app.subtext

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View

enum class Kind { CHAR, SHIFT, BACK, SWITCH, SPACE, ENTER }

class Key(
    val label: String,
    val out: String,
    val weight: Float = 1f,
    val kind: Kind = Kind.CHAR,
    val alts: List<String> = emptyList(),
    val letter: Boolean = false,
    /** Small text under the label, like the letters on a dialer. */
    val sub: String = ""
) {
    val rect = RectF()
    val hint: String get() = alts.firstOrNull() ?: ""
}

class KeyRow(val keys: List<Key>, val indentDp: Float = 0f)

interface KeyListener {
    fun onChar(s: String)
    fun onBack(word: Boolean)
    fun onShift()
    fun onSwitch(target: String)
    fun onSpace()
    fun onEnter()
    fun onCursor(dir: Int)
    fun onPicker()
    fun onGlide(xs: FloatArray, ys: FloatArray, count: Int)
    /** Where the finger was for the key about to be typed. Feeds the spatial autocorrect. */
    fun onTap(x: Float, y: Float) {}
}

/**
 * One canvas for all keys. It tracks every finger on its own, so fast two-thumb typing never drops
 * a letter, and a touch between keys goes to the nearest key.
 */
@SuppressLint("ViewConstructor")
class KeysView(
    ctx: Context,
    private val rows: List<KeyRow>,
    private val keyH: Int,
    private val listener: KeyListener,
    /** 0 off, 1 soft (system), 2 medium, 3 strong. */
    private val haptic: Int,
    private val sound: Boolean,
    private val popups: Boolean,
    private val skin: Skin,
    /** Small corner labels showing what a long press gives. */
    private val hints: Boolean = false,
    /** Capital letters on the keycaps at all times, as on Samsung's keyboard. Off: they follow shift. */
    private val capsAlways: Boolean = false,
    private val holdMs: Long = 320
) : View(ctx) {

    private val vibrator = ctx.getSystemService(Context.VIBRATOR_SERVICE) as? android.os.Vibrator

    /** Keys released a moment ago. They stay lit briefly so even the fastest tap is visible. */
    private val linger = ArrayList<Pair<Key, Long>>()

    /** Dial pad: large digits. */
    var pad = false

    var shift = 0
        set(v) { if (field != v) { field = v; invalidate() } }
    var accent = 0xFFFF5C8A.toInt()
        set(v) { field = v; invalidate() }
    var enterLabel = "⏎"
        set(v) { field = v; invalidate() }
    /** Slide-to-type. On only for the letter board when the word list is loaded. */
    var glide = false
    var spaceLabel = skin.spaceText.ifEmpty { "Subtext" }
        set(v) { field = v; invalidate() }

    private class Press(var key: Key, val downX: Float) {
        var lastX = downX
        var lastY = 0f
        var consumed = false
        var cursor = false
        var alts: List<String>? = null
        var altSel = 0
        var altLeft = 0f
        var altCell = 0f
        var repeats = 0
        var longPress: Runnable? = null
        var repeat: Runnable? = null
        var gliding = false
        var px = FloatArray(64)
        var py = FloatArray(64)
        var n = 0
        fun add(x: Float, y: Float) {
            if (n == px.size) { px = px.copyOf(n * 2); py = py.copyOf(n * 2) }
            px[n] = x; py[n] = y; n++
        }
    }

    private val trail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val trailPath = android.graphics.Path()

    /** Centers of the letter keys a to z, for the glide decoder. */
    fun letterCenters(): Pair<FloatArray, FloatArray> {
        val cx = FloatArray(26)
        val cy = FloatArray(26)
        for (row in rows) for (k in row.keys) if (k.letter && k.label.length == 1 && k.label[0] in 'a'..'z') {
            cx[k.label[0] - 'a'] = k.rect.centerX()
            cy[k.label[0] - 'a'] = k.rect.centerY()
        }
        return cx to cy
    }
    val letterWidth: Float get() = width / 10f

    private val presses = HashMap<Int, Press>()
    private val handler = Handler(Looper.getMainLooper())
    private val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = 0xFFFFFFFF.toInt() }
    private val tmp = RectF()

    private val cKey = skin.key
    private val cDark = skin.keyAlt
    private val cDown = skin.down
    private val cPop = skin.pop
    private val cDim = skin.dim
    private val cText = skin.text

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
    private fun sp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, resources.displayMetrics)

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(wSpec), rows.size * keyH)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        for ((i, row) in rows.withIndex()) {
            val indent = dp(row.indentDp)
            val avail = w - indent * 2
            val total = row.keys.sumOf { it.weight.toDouble() }.toFloat()
            var x = indent
            for (k in row.keys) {
                val kw = avail * k.weight / total
                k.rect.set(x, (i * keyH).toFloat(), x + kw, ((i + 1) * keyH).toFloat())
                x += kw
            }
        }
    }

    // ------------------------------------------------------------------ drawing

    private fun centerText(c: Canvas, s: String, cx: Float, cy: Float) {
        c.drawText(s, cx, cy - (text.descent() + text.ascent()) / 2, text)
    }

    private fun shown(k: Key): String = when {
        k.kind == Kind.ENTER -> enterLabel
        k.kind == Kind.SPACE -> spaceLabel
        k.kind == Kind.SHIFT -> if (shift == 2) "⇪" else "⇧"
        k.letter && (shift > 0 || capsAlways) -> k.label.uppercase()
        else -> k.label
    }

    override fun onDraw(c: Canvas) {
        val gx = dp(2.5f)
        val gy = dp(4f)
        val rad = dp(skin.radius)
        val now = android.os.SystemClock.uptimeMillis()
        linger.removeAll { it.second <= now }
        val down = presses.values.filter { !it.gliding }.map { it.key }.toSet() + linger.map { it.first }

        for (row in rows) for (k in row.keys) {
            tmp.set(k.rect.left + gx, k.rect.top + gy, k.rect.right - gx, k.rect.bottom - gy)
            if (skin.shadow != 0 && !down.contains(k)) {
                fill.color = skin.shadow
                tmp.offset(0f, dp(1.3f))
                c.drawRoundRect(tmp, rad, rad, fill)
                tmp.offset(0f, -dp(1.3f))
            }
            fill.color = when {
                down.contains(k) -> cDown
                k.kind == Kind.ENTER && skin.accentEnter -> accent
                k.kind == Kind.SHIFT && shift > 0 && skin.activeTint == 0 -> cDown
                k.kind == Kind.CHAR || k.kind == Kind.SPACE -> cKey
                else -> cDark
            }
            c.drawRoundRect(tmp, rad, rad, fill)

            val s = shown(k)
            text.typeface = Typeface.DEFAULT
            text.color = when {
                k.kind == Kind.ENTER && skin.accentEnter -> 0xFF101216.toInt()
                k.kind == Kind.SHIFT && shift > 0 && skin.activeTint != 0 -> skin.activeTint
                k.kind == Kind.SPACE -> if (skin.spaceText.isNotEmpty()) cText else cDim
                else -> cText
            }
            text.textSize = when {
                pad && k.kind == Kind.CHAR -> sp(27f)
                k.kind == Kind.SPACE -> sp(if (skin.spaceText.isNotEmpty()) 14f else 12f)
                k.kind == Kind.CHAR && s.length <= 2 -> sp(if (capsAlways) 23f else 22f)
                k.kind == Kind.CHAR -> sp(18f)
                s.length > 2 -> sp(14f)
                else -> sp(20f)
            }
            centerText(c, s, tmp.centerX(), tmp.centerY() + (if (k.sub.isNotEmpty()) -dp(6f) else if (hints && k.hint.isNotEmpty()) dp(2f) else 0f))
            if (k.sub.isNotEmpty()) {
                text.textSize = sp(10f)
                text.color = cDim
                centerText(c, k.sub, tmp.centerX(), tmp.bottom - dp(9f))
            }

            if (hints && k.hint.isNotEmpty()) {
                text.textSize = sp(10f)
                text.color = cDim
                c.drawText(k.hint, tmp.right - dp(7f), tmp.top + dp(12f), text)
            }
        }

        // Popups go on top of everything, and may reach above this view.
        for (p in presses.values) {
            if (p.gliding) {
                if (p.n > 1) {
                    trailPath.reset()
                    val from = maxOf(0, p.n - 70)
                    trailPath.moveTo(p.px[from], p.py[from])
                    for (i in from + 1 until p.n) trailPath.lineTo(p.px[i], p.py[i])
                    trail.color = (accent and 0x00FFFFFF) or 0xB0000000.toInt()
                    trail.strokeWidth = dp(6f)
                    c.drawPath(trailPath, trail)
                }
                continue
            }
            val k = p.key
            val alts = p.alts
            if (alts != null) {
                val top = k.rect.top - keyH + gy
                tmp.set(p.altLeft, top, p.altLeft + p.altCell * alts.size, top + keyH - gy)
                fill.color = cPop
                c.drawRoundRect(tmp, rad, rad, fill)
                for ((i, a) in alts.withIndex()) {
                    val l = p.altLeft + i * p.altCell
                    if (i == p.altSel) {
                        tmp.set(l + gx, top + gx, l + p.altCell - gx, top + keyH - gy - gx)
                        fill.color = accent
                        c.drawRoundRect(tmp, rad, rad, fill)
                    }
                    text.textSize = sp(21f)
                    text.color = if (i == p.altSel) 0xFF101216.toInt() else cText
                    centerText(c, if (shift > 0 && a.length == 1 && a[0].isLetter()) a.uppercase() else a, l + p.altCell / 2, top + (keyH - gy) / 2)
                }
            } else if (popups && k.kind == Kind.CHAR && !p.consumed) popup(c, k, gy)
        }
        if (popups) for ((k, _) in linger) if (k.kind == Kind.CHAR) popup(c, k, gy)
    }

    private fun popup(c: Canvas, k: Key, gy: Float) {
        val w = maxOf(k.rect.width() * 1.3f, dp(46f))
        val h = keyH * 1.1f
        var l = k.rect.centerX() - w / 2
        l = l.coerceIn(dp(2f), width - w - dp(2f))
        val top = k.rect.top - h + gy
        tmp.set(l, top, l + w, top + h - gy)
        fill.color = cPop
        c.drawRoundRect(tmp, dp(10f), dp(10f), fill)
        text.typeface = Typeface.DEFAULT
        text.textSize = sp(30f)
        text.color = cText
        centerText(c, shown(k), tmp.centerX(), tmp.centerY())
    }

    // ------------------------------------------------------------------ touch

    private fun keyAt(x: Float, y: Float): Key {
        val r = (y / keyH).toInt().coerceIn(0, rows.size - 1)
        val keys = rows[r].keys
        for (k in keys) if (x < k.rect.right) return k
        return keys.last()
    }

    private fun feedback() {
        when (haptic) {
            1 -> {
                @Suppress("DEPRECATION")
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP, HapticFeedbackConstants.FLAG_IGNORE_GLOBAL_SETTING)
            }
            2, 3 -> try {
                vibrator?.vibrate(android.os.VibrationEffect.createOneShot(if (haptic == 2) 12L else 22L, if (haptic == 2) 110 else 230))
            } catch (e: Exception) { }
        }
        if (sound) audio?.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 0.4f)
    }

    private fun fire(k: Key, p: Press? = null) {
        when (k.kind) {
            Kind.CHAR -> { if (p != null && k.letter) listener.onTap(p.lastX, p.lastY); listener.onChar(k.out) }
            Kind.SWITCH -> listener.onSwitch(k.out)
            Kind.SPACE -> listener.onSpace()
            Kind.ENTER -> listener.onEnter()
            Kind.SHIFT, Kind.BACK -> {}
        }
    }

    private fun stopTimers(p: Press) {
        p.longPress?.let { handler.removeCallbacks(it) }
        p.repeat?.let { handler.removeCallbacks(it) }
        p.longPress = null
        p.repeat = null
    }

    private fun armLongPress(p: Press) {
        p.longPress?.let { handler.removeCallbacks(it) }
        val r = Runnable {
            if (p.consumed) return@Runnable
            val k = p.key
            when {
                k.kind == Kind.SPACE -> { p.consumed = true; feedback(); listener.onPicker() }
                k.kind == Kind.CHAR && k.alts.size == 1 -> { p.consumed = true; feedback(); listener.onChar(k.alts[0]); invalidate() }
                k.kind == Kind.CHAR && k.alts.size > 1 -> {
                    feedback()
                    p.alts = k.alts
                    p.altCell = maxOf(k.rect.width(), dp(42f))
                    val total = p.altCell * k.alts.size
                    p.altLeft = (k.rect.centerX() - p.altCell / 2).coerceIn(0f, maxOf(0f, width - total))
                    p.altSel = ((p.lastX - p.altLeft) / p.altCell).toInt().coerceIn(0, k.alts.size - 1)
                    invalidate()
                }
            }
        }
        p.longPress = r
        handler.postDelayed(r, holdMs)
    }

    private fun down(id: Int, x: Float, y: Float) {
        // A second finger landing means the first key is decided. Commit it now.
        for (o in presses.values) if (!o.consumed && o.alts == null && o.key.kind == Kind.CHAR) {
            o.consumed = true
            stopTimers(o)
            fire(o.key, o)
        }
        val k = keyAt(x, y)
        val p = Press(k, x)
        p.lastY = y
        p.add(x, y)
        presses[id] = p
        feedback()
        when (k.kind) {
            Kind.SHIFT -> { p.consumed = true; listener.onShift() }
            Kind.BACK -> {
                p.consumed = true
                listener.onBack(false)
                val r = object : Runnable {
                    override fun run() {
                        p.repeats++
                        val word = p.repeats > 14
                        listener.onBack(word)
                        handler.postDelayed(this, if (word) 170L else maxOf(34L, 75L - p.repeats * 3))
                    }
                }
                p.repeat = r
                handler.postDelayed(r, 380)
            }
            else -> armLongPress(p)
        }
        invalidate()
    }

    private fun move(id: Int, x: Float, y: Float) {
        val p = presses[id] ?: return
        p.lastY = y
        if (p.gliding) { p.add(x, y); invalidate(); return }
        val alts = p.alts
        if (alts != null) {
            val sel = ((x - p.altLeft) / p.altCell).toInt().coerceIn(0, alts.size - 1)
            if (sel != p.altSel) { p.altSel = sel; invalidate() }
            p.lastX = x
            return
        }
        if (p.key.kind == Kind.BACK) {
            if (!p.cursor && p.downX - x > dp(22f)) {
                p.cursor = true
                stopTimers(p)
                p.lastX = x + dp(26f)
            }
            if (p.cursor) {
                val step = dp(26f)
                while (p.lastX - x >= step) { feedback(); listener.onBack(true); p.lastX -= step }
            }
            return
        }
        if (p.key.kind == Kind.SPACE) {
            if (!p.cursor && Math.abs(x - p.downX) > dp(18f)) {
                p.cursor = true
                p.consumed = true
                stopTimers(p)
                p.lastX = x
            }
            if (p.cursor) {
                val step = dp(11f)
                while (x - p.lastX > step) { listener.onCursor(1); p.lastX += step }
                while (p.lastX - x > step) { listener.onCursor(-1); p.lastX -= step }
            }
            return
        }
        p.lastX = x
        if (p.key.kind == Kind.CHAR && !p.consumed) {
            val k = keyAt(x, y)
            if (k !== p.key && k.kind == Kind.CHAR) {
                if (glide && p.key.letter && k.letter && presses.size == 1) {
                    p.gliding = true
                    p.consumed = true
                    stopTimers(p)
                    p.add(x, y)
                } else {
                    p.key = k
                    armLongPress(p)
                }
                invalidate()
            } else if (glide && p.key.letter) p.add(x, y)
        }
    }

    private fun up(id: Int) {
        val p = presses.remove(id) ?: return
        stopTimers(p)
        val alts = p.alts
        if (p.gliding) listener.onGlide(p.px, p.py, p.n)
        else if (alts != null) listener.onChar(alts[p.altSel])
        else if (!p.consumed) {
            if (p.key.kind == Kind.CHAR || p.key.kind == Kind.SPACE || p.key.kind == Kind.ENTER) {
                linger.add(p.key to android.os.SystemClock.uptimeMillis() + 70)
                postInvalidateDelayed(80)
            }
            fire(p.key, p)
        }
        invalidate()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                down(e.getPointerId(i), e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_MOVE -> for (i in 0 until e.pointerCount) move(e.getPointerId(i), e.getX(i), e.getY(i))
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> up(e.getPointerId(e.actionIndex))
            MotionEvent.ACTION_CANCEL -> {
                presses.values.forEach { stopTimers(it) }
                presses.clear()
                invalidate()
            }
        }
        return true
    }

    override fun onDetachedFromWindow() {
        presses.values.forEach { stopTimers(it) }
        presses.clear()
        super.onDetachedFromWindow()
    }
}
