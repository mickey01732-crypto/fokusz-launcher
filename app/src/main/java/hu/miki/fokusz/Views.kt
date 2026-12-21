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

    /** Számlap: 0 klasszikus, 1 ecset, 2 pontok, 3 szöveges. */
    var face = 0
        set(v) { field = v; invalidate() }
    var textTypeface: android.graphics.Typeface? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = MainActivity.INK }
    private val faint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = MainActivity.TICK }
    private val textPaint = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG).apply { color = MainActivity.INK }
    private val brushPath = android.graphics.Path()

    /** A fókuszblokk vége (ms), 0 ha nincs aktív blokk. */
    var focusEnd: Long = 0L
        set(v) { field = v; invalidate() }

    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = MainActivity.RING; strokeWidth = 1f
    }
    private val tickGold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = accent; strokeWidth = 1.5f; strokeCap = Paint.Cap.ROUND
    }
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = MainActivity.TICK; strokeWidth = 1f; strokeCap = Paint.Cap.ROUND
    }
    private val hourHand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = MainActivity.INK; strokeWidth = 3f; strokeCap = Paint.Cap.ROUND
    }
    private val minuteHand = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = MainActivity.INK; strokeWidth = 1.5f; strokeCap = Paint.Cap.ROUND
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
        if (face != 3) c.drawCircle(100f, 100f, 96f, ring)

        val cal = Calendar.getInstance()
        val m = cal.get(Calendar.MINUTE) + cal.get(Calendar.SECOND) / 60f
        val h = (cal.get(Calendar.HOUR) % 12) + m / 60f

        val now = System.currentTimeMillis()
        if (focusEnd > now) {
            val leftMin = (focusEnd - now) / 60_000f
            val startDeg = m * 6f - 90f
            c.drawArc(arcBox, startDeg, (leftMin.coerceAtMost(59.9f)) * 6f, false, arc)
        }

        when (face) {
            1 -> { // ecset: kúposodó, tusvonás-szerű mutatók
                c.drawLine(100f, 10f, 100f, 24f, tickGold)
                brushHand(c, h * 30f, 52f, 7f)
                brushHand(c, m * 6f, 80f, 4f)
                c.drawCircle(100f, 100f, 4.5f, dot)
            }
            2 -> { // pontok: 12 pont a peremen, a perc arany pont, az óra belső pont
                for (i in 0 until 12) {
                    val a = Math.toRadians(i * 30.0)
                    val r = if (i % 3 == 0) 3.2f else 2f
                    c.drawCircle((100 + 84 * sin(a)).toFloat(), (100 - 84 * cos(a)).toFloat(), r, faint)
                }
                val am = Math.toRadians(m * 6.0)
                c.drawCircle((100 + 84 * sin(am)).toFloat(), (100 - 84 * cos(am)).toFloat(), 6f, dot)
                val ah = Math.toRadians(h * 30.0)
                c.drawCircle((100 + 52 * sin(ah)).toFloat(), (100 - 52 * cos(ah)).toFloat(), 7f, fill)
            }
            3 -> { // szöveges: „háromnegyed tíz”
                c.restore()
                drawWords(c, cal)
                c.save()
                c.scale(s, s)
            }
            else -> {
                c.drawLine(100f, 10f, 100f, 24f, tickGold)
                c.drawLine(176f, 100f, 190f, 100f, tick)
                c.drawLine(100f, 176f, 100f, 190f, tick)
                c.drawLine(10f, 100f, 24f, 100f, tick)
                hand(c, h * 30f, 50f, hourHand)
                hand(c, m * 6f, 78f, minuteHand)
                c.drawCircle(100f, 100f, 4f, dot)
            }
        }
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

    private fun brushHand(c: Canvas, deg: Float, len: Float, w: Float) {
        c.save()
        c.rotate(deg, 100f, 100f)
        brushPath.reset()
        brushPath.moveTo(100f - w / 2, 108f)
        brushPath.quadTo(100f - w * 0.7f, 100f - len * 0.4f, 100f - 0.4f, 100f - len)
        brushPath.lineTo(100f + 0.4f, 100f - len)
        brushPath.quadTo(100f + w * 0.6f, 100f - len * 0.45f, 100f + w / 2, 108f)
        brushPath.close()
        c.drawPath(brushPath, fill)
        c.restore()
    }

    private fun drawWords(c: Canvas, cal: Calendar) {
        val text = HungarianTime.words(cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
        textPaint.typeface = textTypeface
        textPaint.textSize = width * 0.18f
        val layout = android.text.StaticLayout.Builder.obtain(text, 0, text.length, textPaint, width)
            .setLineSpacing(0f, 0.95f).build()
        c.save()
        c.translate(0f, (height - layout.height) / 2f)
        layout.draw(c)
        c.restore()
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
        style = Paint.Style.STROKE; color = MainActivity.TICK; strokeWidth = 1f * d
    }
    private val today = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = MainActivity.MUTED; strokeWidth = 1f * d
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

/** A launcher saját kintsugi háttere: ugyanazzal a kivágással, mint a varrat-effektek. */
object Backdrop {
    const val W = 1080f
    const val H = 2400f

    fun centerCrop(w: Int, h: Int, out: RectF) {
        if (w == 0 || h == 0) { out.set(0f, 0f, 0f, 0f); return }
        val sc = maxOf(w / W, h / H)
        val dw = W * sc
        val dh = H * sc
        out.set((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f)
    }
}

class BackdropView(ctx: Context, light: Boolean) : View(ctx) {
    private val bmp: android.graphics.Bitmap? = try {
        android.graphics.BitmapFactory.decodeResource(resources,
            if (light) R.drawable.wall_light else R.drawable.wall_dark,
            android.graphics.BitmapFactory.Options().apply {
                inScaled = false
                inPreferredConfig = android.graphics.Bitmap.Config.RGB_565
            })
    } catch (_: Throwable) { null }
    private val p = Paint(Paint.FILTER_BITMAP_FLAG)
    private val dst = RectF()

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val b = bmp ?: return
        Backdrop.centerCrop(width, height, dst)
        c.drawBitmap(b, null, dst, p)
    }
}

/**
 * A kintsugi varrat a háttérképből kivágott pontos formájával:
 * feloldáskor felizzik, töltés közben alulról megtelik, és időnként finom csillogás fut végig rajta.
 */
class SeamGlow(ctx: Context, private val accent: Int) : View(ctx) {
    private var a = 0f
    private var charge = -1f      // 0..1 töltés közben, -1 ha nem tölt
    private var shownCharge = 0f
    private var shine = -1f       // a csillogó sáv helye 0..1, -1 ha épp nincs
    private val mask: android.graphics.Bitmap? = try {
        android.graphics.BitmapFactory.decodeResource(resources, R.drawable.seam_mask,
            android.graphics.BitmapFactory.Options().apply { inScaled = false })
    } catch (_: Throwable) { null }
    private val dst = RectF()
    private val tint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val band = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.DST_IN)
    }
    private var shimmerOn = false
    private var shimmerAnim: android.animation.ValueAnimator? = null
    private val loop = Runnable { sweep() }

    private val filters = HashMap<Int, android.graphics.ColorFilter>()
    private var shader: android.graphics.RadialGradient? = null
    private var shaderR = 0f
    private val shaderM = android.graphics.Matrix()

    private fun drawMask(c: Canvas, color: Int, alpha: Float) {
        val m = mask ?: return
        tint.colorFilter = filters.getOrPut(color) {
            android.graphics.PorterDuffColorFilter(color, android.graphics.PorterDuff.Mode.SRC_IN)
        }
        tint.alpha = (alpha * 255).toInt().coerceIn(0, 255)
        c.drawBitmap(m, null, dst, tint)
    }

    fun pulse() {
        android.animation.ValueAnimator.ofFloat(0f, 1f, 0f).apply {
            duration = 2600
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            addUpdateListener { a = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    /** Lassú, ismétlődő csillogás a varraton (kb. 10 mp-enként egy végigfutás). */
    fun setShimmer(on: Boolean) {
        if (on == shimmerOn) return
        shimmerOn = on
        removeCallbacks(loop)
        shimmerAnim?.cancel()
        shine = -1f
        if (on) postDelayed(loop, 1800) else invalidate()
    }

    private fun sweep() {
        if (!shimmerOn) return
        shimmerAnim = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 3400
            interpolator = android.view.animation.AccelerateDecelerateInterpolator()
            addUpdateListener { shine = it.animatedValue as Float; invalidate() }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    shine = -1f
                    invalidate()
                    if (shimmerOn) postDelayed(loop, 6500L + (Math.random() * 4000).toLong())
                }
            })
            start()
        }
    }

    /** [pct] 0–100 töltés közben, null ha nincs töltőn. */
    fun setCharging(pct: Int?) {
        val target = if (pct == null) -1f else pct / 100f
        if (target < 0f) { charge = -1f; invalidate(); return }
        val from = if (charge < 0f) 0f else shownCharge
        val full = pct!! >= 100 && charge in 0f..0.99f
        charge = target
        android.animation.ValueAnimator.ofFloat(from, target).apply {
            duration = 1500
            addUpdateListener { shownCharge = it.animatedValue as Float; invalidate() }
            start()
        }
        if (full) pulse()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        Backdrop.centerCrop(width, height, dst)
        val bright = Color.parseColor("#FFE3A0")

        // töltés: alulról fölfelé telik meg a varrat
        if (charge >= 0f && shownCharge > 0f) {
            val top = dst.top + dst.height() * 0.817f * (1f - shownCharge)
            c.save()
            c.clipRect(0f, top, width.toFloat(), height.toFloat())
            drawMask(c, accent, 0.55f)
            c.restore()
        }

        // csillogás: egy ferde fénysáv fut végig jobb fentről bal lefelé
        if (shine >= 0f && mask != null) {
            val cx = width * (0.95f - 1.1f * shine)
            val cy = height * (-0.1f + 1.0f * shine)
            val r = width * 0.22f * 2.2f
            if (shader == null || shaderR != r) {
                shaderR = r
                shader = android.graphics.RadialGradient(
                    0f, 0f, r,
                    intArrayOf(Color.WHITE, Color.argb(90, 255, 255, 255), Color.TRANSPARENT),
                    floatArrayOf(0f, 0.35f, 1f), android.graphics.Shader.TileMode.CLAMP,
                )
            }
            shaderM.setTranslate(cx, cy)
            shader!!.setLocalMatrix(shaderM)
            band.shader = shader
            // csak a fénysáv körüli téglalapot rajzoljuk külön rétegbe, nem az egész képernyőt
            val l = maxOf(0f, cx - r); val t = maxOf(0f, cy - r)
            val rr = minOf(width.toFloat(), cx + r); val b = minOf(height.toFloat(), cy + r)
            if (rr > l && b > t) {
                val layer = c.saveLayer(l, t, rr, b, null)
                c.clipRect(l, t, rr, b)
                drawMask(c, bright, 0.75f)
                c.drawRect(l, t, rr, b, band)
                c.restoreToCount(layer)
            }
        }

        // feloldáskori felizzás
        if (a > 0f) {
            drawMask(c, bright, 0.65f * a)
            drawMask(c, accent, 0.35f * a)
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        setShimmer(false)
    }
}

/** Vékony ív a napkelte és napnyugta között, rajta egy arany pont a nap mostani helyén. */
class SunArcView(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1f * d; color = MainActivity.TICK; strokeCap = Paint.Cap.ROUND
    }
    private val sun = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = MainActivity.GOLD }
    private val box = RectF()
    var rise = 0L
    var set = 0L

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (rise <= 0 || set <= rise) return
        val pad = 4 * d
        box.set(pad, pad, width - pad, (height - pad) * 2 - pad)
        line.alpha = 160
        c.drawArc(box, 180f, 180f, false, line)
        c.drawLine(0f, height - pad, width.toFloat(), height - pad, line.apply { alpha = 70 })
        val now = System.currentTimeMillis()
        val f = (now - rise).toFloat() / (set - rise)
        if (f in 0f..1f) {
            val ang = Math.toRadians((180 + 180 * f).toDouble())
            val cx = box.centerX() + box.width() / 2 * kotlin.math.cos(ang).toFloat()
            val cy = box.centerY() + box.height() / 2 * kotlin.math.sin(ang).toFloat()
            c.drawCircle(cx, cy, 3.2f * d, sun)
        }
    }
}

/** Néhány nagyon lassan mozgó elem: évszak, vagy az aktuális időjárás szerint. */
class SeasonParticles(ctx: Context) : View(ctx) {
    private val d = resources.displayMetrics.density
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; strokeCap = Paint.Cap.ROUND }
    private val rnd = java.util.Random()
    // 0 hó, 1 szirom, 2 szentjánosbogár, 3 levél, 4 eső, 5 köd, 6 csillag
    private var kind = 0
    private val n = 8
    private val xs = FloatArray(n); private val ys = FloatArray(n)
    private val vx = FloatArray(n); private val vy = FloatArray(n)
    private val rot = FloatArray(n); private val sz = FloatArray(n)
    private var running = false
    private var last = 0L
    /** Csak akkor mozog, ha a kezdőképernyő látszik (nincs fölötte fiók, panel stb.). */
    var active: () -> Boolean = { true }

    private val count get() = when (kind) { 4 -> 8; 5 -> 3; 6 -> 7; else -> 4 }

    /** Az évszak (hónap) alapján, de ha az időjárás esős, ködös vagy havas, vagy derült éjszaka van, az elsőbbséget kap. */
    fun configure(month: Int, weatherCode: Int, night: Boolean) {
        val old = kind
        kind = when (weatherCode) {
            in 51..67, in 80..82, in 95..99 -> 4
            45, 48 -> 5
            in 71..77, 85, 86 -> 0
            0, 1 -> if (night) 6 else season(month)
            else -> season(month)
        }
        val light = MainActivity.LIGHT
        p.color = when (kind) {
            0 -> Color.parseColor(if (light) "#9A948A" else "#E8E4DC")
            1 -> Color.parseColor("#E3B5BE")
            2 -> Color.parseColor("#D9C27A")
            4 -> Color.parseColor(if (light) "#8E99A6" else "#9FB0C2")
            5 -> Color.parseColor(if (light) "#FFFFFF" else "#C9C4BA")
            6 -> Color.parseColor("#EDE6D8")
            else -> Color.parseColor("#B5793E")
        }
        if (old != kind && width > 0) for (i in 0 until n) spawn(i, true)
    }

    private fun season(month: Int) = when (month) { 12, 1, 2 -> 0; 3, 4, 5 -> 1; 6, 7, 8 -> 2; else -> 3 }

    private fun spawn(i: Int, anywhere: Boolean) {
        xs[i] = rnd.nextFloat() * width
        val up = kind == 2
        ys[i] = if (anywhere || kind == 6 || kind == 5) rnd.nextFloat() * height
            else if (up) height + 10 * d else -20 * d
        rot[i] = rnd.nextFloat() * 360
        when (kind) {
            4 -> { sz[i] = (10 + rnd.nextFloat() * 8) * d; vx[i] = -40 * d; vy[i] = (220 + rnd.nextFloat() * 80) * d }
            5 -> { sz[i] = (90 + rnd.nextFloat() * 70) * d; vx[i] = (rnd.nextFloat() - 0.5f) * 8 * d; vy[i] = 0f }
            6 -> { sz[i] = (0.9f + rnd.nextFloat() * 0.8f) * d; vx[i] = 0f; vy[i] = 0f }
            else -> {
                sz[i] = (if (kind == 0) 2.2f else if (kind == 2) 1.8f else 4.5f) * d * (0.8f + rnd.nextFloat() * 0.5f)
                vx[i] = (rnd.nextFloat() - 0.5f) * 6 * d
                vy[i] = (if (up) -1 else 1) * (10 + rnd.nextFloat() * 10) * d
            }
        }
    }

    fun start() {
        if (running) return
        running = true
        if (width == 0) return
        for (i in 0 until n) spawn(i, true)
        last = System.nanoTime()
        postInvalidateOnAnimation()
    }

    fun stop() { running = false }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        for (i in 0 until n) spawn(i, true)
        if (running) { last = System.nanoTime(); postInvalidateOnAnimation() }
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        if (!running || width == 0) return
        val now = System.nanoTime()
        if (!active()) { last = now; postInvalidateDelayed(500); return }
        val dt = ((now - last) / 1e9f).coerceAtMost(0.1f)
        last = now
        val t = now / 1e9f
        for (i in 0 until count) {
            when (kind) {
                4 -> { // eső: ferde, halvány csíkok
                    xs[i] += vx[i] * dt; ys[i] += vy[i] * dt
                    if (ys[i] > height + 20 * d || xs[i] < -20 * d) { spawn(i, false); xs[i] = rnd.nextFloat() * (width + 60 * d) }
                    p.alpha = 55
                    p.strokeWidth = 1f * d
                    c.drawLine(xs[i], ys[i], xs[i] + sz[i] * 0.18f, ys[i] - sz[i], p)
                }
                5 -> { // köd: nagy, szinte átlátszó foltok
                    xs[i] += vx[i] * dt
                    if (xs[i] < -sz[i]) xs[i] = width + sz[i] else if (xs[i] > width + sz[i]) xs[i] = -sz[i]
                    p.alpha = if (MainActivity.LIGHT) 60 else 16
                    c.drawCircle(xs[i], ys[i], sz[i], p)
                }
                6 -> { // csillagok: halványan pislákolnak
                    p.alpha = (70 + 60 * kotlin.math.sin(t * (0.6f + i * 0.13f) + i * 2f)).toInt().coerceIn(10, 140)
                    c.drawCircle(xs[i], ys[i] * 0.55f, sz[i], p)
                }
                else -> {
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
            }
        }
        postInvalidateDelayed(33) // kb. 30 kép/mp elég a lassú mozgáshoz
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

/** Az idő magyarul, ahogy mondjuk: „negyed tíz”, „öt perc múlva fél kettő”. */
object HungarianTime {
    private val NAMES = arrayOf("tizenkettő", "egy", "kettő", "három", "négy", "öt", "hat",
        "hét", "nyolc", "kilenc", "tíz", "tizenegy", "tizenkettő")

    fun words(hour24: Int, minute: Int): String {
        var m5 = ((minute + 2) / 5) * 5
        var h = hour24 % 12
        if (m5 == 60) { m5 = 0; h = (h + 1) % 12 }
        val cur = NAMES[if (h == 0) 12 else h]
        val next = NAMES[((h + 1) % 12).let { if (it == 0) 12 else it }]
        return when (m5) {
            // „két óra”, de „fél kettő”
            0 -> cur.replace("kettő", "két") + " óra"
            5 -> "öt perccel múlt $cur"
            10 -> "tíz perccel múlt $cur"
            15 -> "negyed $next"
            20 -> "öt perccel múlt negyed $next"
            25 -> "öt perc múlva fél $next"
            30 -> "fél $next"
            35 -> "öt perccel múlt fél $next"
            40 -> "öt perc múlva háromnegyed $next"
            45 -> "háromnegyed $next"
            50 -> "tíz perc múlva $next"
            else -> "öt perc múlva $next"
        }
    }
}
