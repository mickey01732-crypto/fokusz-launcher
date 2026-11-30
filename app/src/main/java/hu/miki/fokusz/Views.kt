package hu.miki.fokusz

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import java.util.Calendar
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/** Letisztult analóg óra; fókuszblokk alatt arany ív mutatja a hátralévő időt. */
class ClockView(ctx: Context, private val accent: Int) : View(ctx) {

    /** A fókuszblokk vége (ms), 0 ha nincs aktív blokk. */
    var focusEnd: Long = 0L
        set(v) { field = v; invalidate() }

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.parseColor("#3A3631"); strokeWidth = 1f
    }
    private val tickGold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = accent; strokeWidth = 1.5f; strokeCap = Paint.Cap.ROUND
    }
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.parseColor("#5A554D"); strokeWidth = 1f; strokeCap = Paint.Cap.ROUND
    }
    private val hourHand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.parseColor("#EDE6D8"); strokeWidth = 3f; strokeCap = Paint.Cap.ROUND
    }
    private val minuteHand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.parseColor("#EDE6D8"); strokeWidth = 1.5f; strokeCap = Paint.Cap.ROUND
    }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = accent; strokeWidth = 3f; strokeCap = Paint.Cap.ROUND
    }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = accent }
    private val arcBox = RectF(8f, 8f, 192f, 192f)

    // ensō: egyetlen ecsetvonásnyi kör a fókuszblokk végén
    private var ensoP = 0f
    private var ensoA = 0f
    private val ensoBox = RectF(30f, 30f, 170f, 170f)
    private val ensoBox2 = RectF(33f, 31f, 168f, 171f)
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = accent; strokeCap = Paint.Cap.ROUND
    }

    fun playEnso() {
        val a = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1600
            interpolator = android.view.animation.DecelerateInterpolator(1.4f)
            addUpdateListener { ensoP = it.animatedValue as Float; ensoA = 1f; invalidate() }
        }
        val fade = android.animation.ValueAnimator.ofFloat(1f, 0f).apply {
            startDelay = 2800
            duration = 1400
            addUpdateListener { ensoA = it.animatedValue as Float; invalidate() }
        }
        android.animation.AnimatorSet().apply { playSequentially(a, fade); start() }
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val s = min(width, height) / 200f
        c.save()
        c.scale(s, s)
        c.drawCircle(100f, 100f, 96f, ring)

        val cal = Calendar.getInstance()
        val m = cal.get(Calendar.MINUTE) + cal.get(Calendar.SECOND) / 60f
        val h = (cal.get(Calendar.HOUR) % 12) + m / 60f

        val now = System.currentTimeMillis()
        if (focusEnd > now) {
            val leftMin = (focusEnd - now) / 60_000f
            val startDeg = m * 6f - 90f
            c.drawArc(arcBox, startDeg, (leftMin.coerceAtMost(59.9f)) * 6f, false, arc)
        }

        c.drawLine(100f, 10f, 100f, 24f, tickGold)
        c.drawLine(176f, 100f, 190f, 100f, tick)
        c.drawLine(100f, 176f, 100f, 190f, tick)
        c.drawLine(10f, 100f, 24f, 100f, tick)

        hand(c, h * 30f, 50f, hourHand)
        hand(c, m * 6f, 78f, minuteHand)
        c.drawCircle(100f, 100f, 4f, dot)
        if (ensoA > 0f && ensoP > 0f) {
            val sweep = 335f * ensoP
            brush.alpha = (ensoA * 230).toInt()
            brush.strokeWidth = 7f
            c.drawArc(ensoBox, -115f, sweep, false, brush)
            brush.alpha = (ensoA * 110).toInt()
            brush.strokeWidth = 3f
            c.drawArc(ensoBox2, -112f, sweep * 0.97f, false, brush)
        }
        c.restore()

        contentDescription = String.format(
            "Óra: %d óra %d perc", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE)
        )
    }

    private fun hand(c: Canvas, deg: Float, len: Float, p: Paint) {
        val a = Math.toRadians(deg.toDouble())
        c.drawLine(100f, 100f, (100 + len * sin(a)).toFloat(), (100 - len * cos(a)).toFloat(), p)
    }
}

/** Hét pötty a hét napjaira (hétfő–vasárnap); arany, ha aznap volt befejezett fókuszblokk. */
class DotsView(ctx: Context, private val accent: Int) : View(ctx) {
    var done: BooleanArray = BooleanArray(7)
        set(v) { field = v; invalidate() }
    var todayIndex = 0
        set(v) { field = v; invalidate() }

    private val d = resources.displayMetrics.density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = accent }
    private val empty = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.parseColor("#5A554D"); strokeWidth = 1f * d
    }
    private val today = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.parseColor("#A8A193"); strokeWidth = 1f * d
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val r = 3f * d
        val gap = 14f * d
        val cy = height / 2f
        for (i in 0 until 7) {
            val cx = r + 1 * d + i * gap
            when {
                done[i] -> c.drawCircle(cx, cy, r, fill)
                i == todayIndex -> c.drawCircle(cx, cy, r, today)
                i < todayIndex -> c.drawCircle(cx, cy, r, empty)
                else -> c.drawCircle(cx, cy, r * 0.45f, empty)
            }
        }
    }
}

/** Lassan táguló-szűkülő arany kör a légzéshez. */
class BreathView(ctx: Context, accent: Int) : View(ctx) {
    var phase = 0f
        set(v) { field = v; invalidate() }
    private val d = resources.displayMetrics.density
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = accent; strokeWidth = 2f * d
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; color = accent; alpha = 28
    }
    private val guide = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.parseColor("#3A3631"); strokeWidth = 1f * d
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val cx = width / 2f
        val cy = height / 2f
        val max = min(width, height) / 2f - 4 * d
        val minR = max * 0.35f
        val r = minR + (max - minR) * phase
        c.drawCircle(cx, cy, max, guide)
        c.drawCircle(cx, cy, r, glow)
        c.drawCircle(cx, cy, r, ring)
    }
}

/** Vékony vonalas médiagomb: 0 = előző, 1 = lejátszás, 2 = szünet, 3 = következő. */
class MediaButton(ctx: Context, var kind: Int, private val tint: Int) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = tint; strokeWidth = 1.6f * d
        strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val path = android.graphics.Path()

    fun set(k: Int) { if (k != kind) { kind = k; invalidate() } }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val cx = width / 2f
        val cy = height / 2f
        val u = 5.5f * d
        path.reset()
        when (kind) {
            1 -> { // ▷
                path.moveTo(cx - u * 0.7f, cy - u); path.lineTo(cx + u, cy); path.lineTo(cx - u * 0.7f, cy + u); path.close()
            }
            2 -> { // ‖
                path.moveTo(cx - u * 0.45f, cy - u); path.lineTo(cx - u * 0.45f, cy + u)
                path.moveTo(cx + u * 0.45f, cy - u); path.lineTo(cx + u * 0.45f, cy + u)
            }
            0 -> { // |◁
                path.moveTo(cx - u, cy - u * 0.8f); path.lineTo(cx - u, cy + u * 0.8f)
                path.moveTo(cx + u * 0.8f, cy - u * 0.8f); path.lineTo(cx - u * 0.4f, cy); path.lineTo(cx + u * 0.8f, cy + u * 0.8f); path.close()
            }
            3 -> { // ▷|
                path.moveTo(cx + u, cy - u * 0.8f); path.lineTo(cx + u, cy + u * 0.8f)
                path.moveTo(cx - u * 0.8f, cy - u * 0.8f); path.lineTo(cx + u * 0.4f, cy); path.lineTo(cx - u * 0.8f, cy + u * 0.8f); path.close()
            }
        }
        c.drawPath(path, p)
    }
}

/** Finom arany fény a kintsugi varrat irányában (jobb fentről bal lefelé). */
class SeamGlow(ctx: Context, private val accent: Int) : View(ctx) {
    private var a = 0f
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = accent
    }

    fun pulse() {
        android.animation.ValueAnimator.ofFloat(0f, 1f, 0f).apply {
            duration = 2600
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            addUpdateListener { a = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (a <= 0f) return
        // a háttérkép varratának hozzávetőleges vonala (1080×2400-as képen: 870,0 → 0,1960)
        val x0 = width * 0.805f
        val y0 = 0f
        val x1 = 0f
        val y1 = height * 0.817f
        for ((w, alpha) in listOf(46f to 18, 22f to 30, 8f to 55)) {
            p.strokeWidth = w * d
            p.alpha = (alpha * a).toInt()
            c.drawLine(x0, y0, x1, y1, p)
        }
    }
}

/** Néhány nagyon lassan hulló/szálló elem a mikroévszakhoz igazítva. */
class SeasonParticles(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val rnd = java.util.Random()
    private var kind = 0 // 0 hó, 1 szirom, 2 szentjánosbogár, 3 levél
    private val xs = FloatArray(4); private val ys = FloatArray(4)
    private val vx = FloatArray(4); private val vy = FloatArray(4)
    private val rot = FloatArray(4); private val sz = FloatArray(4)
    private var running = false
    private var last = 0L

    fun setSeasonByMonth(month: Int) {
        kind = when (month) { 12, 1, 2 -> 0; 3, 4, 5 -> 1; 6, 7, 8 -> 2; else -> 3 }
        p.color = when (kind) {
            0 -> Color.parseColor("#E8E4DC")
            1 -> Color.parseColor("#E3B5BE")
            2 -> Color.parseColor("#D9C27A")
            else -> Color.parseColor("#B5793E")
        }
    }

    private fun spawn(i: Int, anywhere: Boolean) {
        xs[i] = rnd.nextFloat() * width
        ys[i] = if (anywhere) rnd.nextFloat() * height else if (kind == 2) height + 10 * d else -10 * d
        sz[i] = (if (kind == 0) 2.2f else if (kind == 2) 1.8f else 4.5f) * d * (0.8f + rnd.nextFloat() * 0.5f)
        vx[i] = (rnd.nextFloat() - 0.5f) * 6 * d
        vy[i] = (if (kind == 2) -1 else 1) * (10 + rnd.nextFloat() * 10) * d // képpont / mp
        rot[i] = rnd.nextFloat() * 360
    }

    fun start() {
        if (running || width == 0) { running = true; return }
        running = true
        for (i in 0 until 4) spawn(i, true)
        last = System.nanoTime()
        postInvalidateOnAnimation()
    }

    fun stop() { running = false }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        for (i in 0 until 4) spawn(i, true)
        if (running) { last = System.nanoTime(); postInvalidateOnAnimation() }
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (!running || width == 0) return
        val now = System.nanoTime()
        val dt = ((now - last) / 1e9f).coerceAtMost(0.1f)
        last = now
        val t = now / 1e9f
        for (i in 0 until 4) {
            xs[i] += (vx[i] + kotlin.math.sin(t * 0.7f + i) * 5 * d) * dt
            ys[i] += vy[i] * dt
            rot[i] += 20 * dt
            if (ys[i] > height + 20 * d || ys[i] < -20 * d) spawn(i, false)
            p.alpha = if (kind == 2) (60 + 50 * kotlin.math.sin(t * 2 + i)).toInt() else 90
            c.save()
            c.translate(xs[i], ys[i])
            c.rotate(rot[i])
            if (kind == 0 || kind == 2) c.drawCircle(0f, 0f, sz[i], p)
            else c.drawOval(-sz[i], -sz[i] * 0.55f, sz[i], sz[i] * 0.55f, p)
            c.restore()
        }
        postInvalidateOnAnimation()
    }
}

/** Halvány tintacsepp-gyűrű ott, ahol az üres képernyőt megérinted. */
class InkRipple(ctx: Context, accent: Int) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = accent }
    private data class R(val x: Float, val y: Float, val t0: Long)
    private val rs = mutableListOf<R>()

    fun drop(x: Float, y: Float) {
        rs.add(R(x, y, System.nanoTime()))
        if (rs.size > 4) rs.removeAt(0)
        postInvalidateOnAnimation()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val now = System.nanoTime()
        val it = rs.iterator()
        while (it.hasNext()) {
            val r = it.next()
            val t = (now - r.t0) / 1e9f / 1.4f
            if (t >= 1f) { it.remove(); continue }
            val e = 1f - (1f - t) * (1f - t)
            p.strokeWidth = (2.2f - 1.6f * t) * d
            p.alpha = ((1f - t) * 110).toInt()
            c.drawCircle(r.x, r.y, (6 + 70 * e) * d, p)
            p.alpha = ((1f - t) * 45).toInt()
            c.drawCircle(r.x, r.y, (3 + 40 * e) * d, p)
        }
        if (rs.isNotEmpty()) postInvalidateOnAnimation()
    }
}

/** Az aktuális holdfázis halvány rajza. */
class MoonView(ctx: Context) : View(ctx) {
    private val lit = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.parseColor("#2A2824") }
    private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = Color.parseColor("#26241F"); strokeWidth = resources.displayMetrics.density
    }
    private val path = android.graphics.Path()

    /** 0 = újhold, 0,5 = telihold, 1 = újhold. */
    val phase: Double
        get() {
            val synodic = 29.530588853
            val ref = 947182440000.0 // 2000-01-06 18:14 UTC, újhold
            val days = (System.currentTimeMillis() - ref) / 86_400_000.0
            return ((days % synodic) + synodic) % synodic / synodic
        }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val r = min(width, height) / 2f * 0.92f
        val cx = width / 2f
        val cy = height / 2f
        c.drawCircle(cx, cy, r, rim)
        val ph = phase
        val k = kotlin.math.cos(ph * 2 * Math.PI).toFloat() // 1 újhold … -1 telihold
        val waxing = ph < 0.5
        path.reset()
        // a megvilágított rész: egyik oldalon félkör, a másikon ellipszis-ív
        val oval = RectF(cx - r, cy - r, cx + r, cy + r)
        path.arcTo(oval, -90f, if (waxing) 180f else -180f)
        val term = RectF(cx - r * kotlin.math.abs(k), cy - r, cx + r * kotlin.math.abs(k), cy + r)
        val sweep = if (waxing) { if (k > 0) -180f else 180f } else { if (k > 0) 180f else -180f }
        path.arcTo(term, 90f, sweep)
        path.close()
        c.drawPath(path, lit)
    }
}

/** Gyökér, ami felismeri a húzásokat (fel: összes app, le: értesítések, balra: jegyzet). */
class SwipeFrame(ctx: Context) : FrameLayout(ctx) {
    var canSwipeUp: () -> Boolean = { false }
    var canSwipeDown: () -> Boolean = { false }
    var canSwipeLeft: () -> Boolean = { false }
    var canSwipeRight: () -> Boolean = { false }
    var onSwipeUp: () -> Unit = {}
    var onSwipeDown: () -> Unit = {}
    var onSwipeLeft: () -> Unit = {}
    var onSwipeRight: () -> Unit = {}

    private var downX = 0f
    private var downY = 0f
    private var fired = false
    private val threshold = 80 * resources.displayMetrics.density

    private fun track(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = ev.x; downY = ev.y; fired = false }
            MotionEvent.ACTION_MOVE -> if (!fired) {
                val dy = ev.y - downY
                val dx = ev.x - downX
                if (abs(dy) > threshold && abs(dy) > abs(dx) * 1.5f) {
                    if (dy < 0 && canSwipeUp()) { fired = true; onSwipeUp(); return true }
                    if (dy > 0 && canSwipeDown()) { fired = true; onSwipeDown(); return true }
                }
                if (dx < -threshold && abs(dx) > abs(dy) * 1.5f && canSwipeLeft()) {
                    fired = true; onSwipeLeft(); return true
                }
                if (dx > threshold && abs(dx) > abs(dy) * 1.5f && canSwipeRight()) {
                    fired = true; onSwipeRight(); return true
                }
            }
        }
        return false
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = track(ev)

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        track(ev)
        return true
    }
}
