package hu.miki.fokusz

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.VibratorManager
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/** Hat egymásra rakott V alakú rangcsík: alulról telik, a kész arany, a következő világos, a többi halvány. */
class ChevronView(ctx: Context) : View(ctx) {
    var lit = 0
        set(v) { field = v; contentDescription = "$v edzés kész a heti 6-ból"; invalidate() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    override fun onDraw(c: Canvas) {
        val s = min(width / 100f, height / 108f)
        c.save()
        c.translate((width - 100 * s) / 2, (height - 108 * s) / 2)
        c.scale(s, s)
        for (i in 0 until 6) {
            val y = 70f - i * 14f
            path.rewind()
            path.moveTo(4f, y + 26); path.lineTo(50f, y); path.lineTo(96f, y + 26)
            path.lineTo(96f, y + 36); path.lineTo(50f, y + 10); path.lineTo(4f, y + 36); path.close()
            paint.color = when { i < lit -> MainActivity.GOLD; i == lit -> MainActivity.INK; else -> MainActivity.RING }
            c.drawPath(path, paint)
        }
        c.restore()
    }
}

/** Rövid sípszók: zene fölött is szólnak, a zenét nem állítják meg. */
private class Beeper {
    private val rate = 44100
    private fun tone(freq: Double, ms: Int): AudioTrack? = try {
        val n = rate * ms / 1000
        val fade = rate / 100
        val pcm = ShortArray(n) { i ->
            val env = min(1.0, min(i, n - 1 - i).toDouble() / fade)
            (sin(2 * PI * freq * i / rate) * env * 0.6 * Short.MAX_VALUE).toInt().toShort()
        }
        AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
            .setAudioFormat(AudioFormat.Builder().setSampleRate(rate).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(n * 2).build()
            .also { it.write(pcm, 0, n) }
    } catch (_: Exception) { null }

    private val work = tone(1040.0, 450)
    private val rest = tone(520.0, 450)
    private val tick = tone(700.0, 110)
    private val done = tone(1200.0, 900)

    private fun play(t: AudioTrack?) = try { t?.stop(); t?.reloadStaticData(); t?.play() } catch (_: Exception) {}
    fun work() { play(work) }
    fun rest() { play(rest) }
    fun tick() { play(tick) }
    fun done() { play(done) }
    fun release() = listOf(work, rest, tick, done).forEach { try { it?.release() } catch (_: Exception) {} }
}

/** A panel kártyája és a teljes képernyős edzésóra. Mindkettő ugyanazt a naplót olvassa és írja. */
class WorkoutUi(
    private val act: Activity, private val prefs: SharedPreferences,
    private val fMed: Typeface, private val fSemi: Typeface, private val fItal: Typeface,
    private val onChange: () -> Unit,
) {
    companion object {
        const val DAYS = "wo_days"
        const val TESTS = "wo_tests"
        const val LEVEL = "wo_level"
        const val RUN = "wo_run"
        private val MONTHS = listOf("január", "február", "március", "április", "május", "június", "július",
            "augusztus", "szeptember", "október", "november", "december")
    }

    private enum class Screen { NONE, PLAN, RUN, FORM, DONE, LOG }

    val card = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
    val layer = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(Color.parseColor(if (MainActivity.LIGHT) "#EFE9DE" else "#121214"))
        visibility = View.GONE
        isClickable = true
    }

    private val handler = Handler(Looper.getMainLooper())
    private val vibrator = act.getSystemService(VibratorManager::class.java)?.defaultVibrator
    private var beeper: Beeper? = null
    private var screen = Screen.NONE
    private var run: WorkoutRun? = null
    private var steps: List<Workout.Step> = emptyList()
    private var lastStep = -1
    private var lastTick = 0
    private var month = YearMonth.now()
    private var formDay = LocalDate.now()
    private var closed = false

    val visible: Boolean get() = layer.visibility == View.VISIBLE
    val running: Boolean get() = run != null

    private fun log() = WorkoutLog.decode(prefs.getString(DAYS, null))
    private fun tests() = WorkoutTests.decode(prefs.getString(TESTS, null))
    private fun level() = prefs.getInt(LEVEL, 1).coerceIn(0, 2)
    private fun now() = SystemClock.elapsedRealtime()
    private fun boot() = System.currentTimeMillis() - now()

    private fun mark(day: LocalDate, state: String?) {
        prefs.edit().putString(DAYS, log().with(day, state).encode()).apply()
        refresh()
        onChange()
    }

    // ---------- kártya ----------

    private val chevrons = ChevronView(act)
    private val cardTitle = label("", 32f, fMed, MainActivity.INK)
    private val cardSub = label("", 17f, fMed, MainActivity.MUTED)
    private val cardRank = label("", 17f, fItal, MainActivity.INK)
    private val bStart = button("Indítás", filled = true) { if (run != null) reopen() else start() }
    private val bDone = button("Kész") { doneWithoutClock() }
    private val bMini = button("2 perc") { mini() }
    private val bUndo = button("Visszavonás") { mark(LocalDate.now(), null) }

    init {
        card.addView(label("REGGELI EDZÉS", 13f, fSemi, MainActivity.GOLD).apply {
            letterSpacing = 0.23f; minHeight = dp(32); gravity = Gravity.CENTER_VERTICAL
        }, lp())
        val row = LinearLayout(act).apply {
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { if (run != null) reopen() else showPlan() }
        }
        val text = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        text.addView(cardTitle, lp())
        text.addView(cardSub, lp().apply { topMargin = dp(6) })
        text.addView(cardRank, lp().apply { topMargin = dp(6) })
        row.addView(text, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(12) })
        row.addView(chevrons, LinearLayout.LayoutParams(dp(84), dp(91)))
        card.addView(row, lp(MATCH_PARENT).apply { topMargin = dp(4) })
        val buttons = LinearLayout(act)
        buttons.addView(bStart, LinearLayout.LayoutParams(0, dp(48), 1.15f))
        buttons.addView(bDone, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(8) })
        buttons.addView(bMini, LinearLayout.LayoutParams(0, dp(48), 1f).apply { marginStart = dp(8) })
        buttons.addView(bUndo, LinearLayout.LayoutParams(0, dp(48), 1.3f).apply { marginStart = dp(8) })
        card.addView(buttons, lp(MATCH_PARENT).apply { topMargin = dp(14) })
        refresh()
    }

    fun refresh() {
        val log = log()
        val today = LocalDate.now()
        val state = log.state(today)
        val n = log.total
        val full = state == WorkoutLog.FULL
        chevrons.lit = log.litChevrons(today)
        cardTitle.text = if (full) "Mai kész" else Workout.kindOf(n).title
        cardSub.text = when {
            full -> "Holnap: ${Workout.kindOf(n).title}"
            state == WorkoutLog.MINI -> "2 perc megvolt, teljesre cserélhető"
            else -> Workout.load(n)
        }
        val s = log.streak(today)
        cardRank.text = "${Workout.rank(n)}, ${if (s == 0) "ma indul" else "$s nap"}"
        bStart.text = if (run != null) "Folytatás" else "Indítás"
        bDone.visibility = if (full) View.GONE else View.VISIBLE
        bMini.visibility = if (state == null) View.VISIBLE else View.GONE
        bUndo.visibility = if (state != null) View.VISIBLE else View.GONE
    }

    private fun doneWithoutClock() {
        if (Workout.kindOf(log().total) == Workout.Kind.TEST) showForm(LocalDate.now(), null)
        else mark(LocalDate.now(), WorkoutLog.FULL)
    }

    private fun mini() {
        val today = LocalDate.now()
        dialog().setTitle("Csak 2 perc").setMessage("${Workout.MINI}\n\nA sorozat él, a programban nem lépsz előre.\n\n${Workout.WARNING}")
            .setPositiveButton("Megvolt") { _, _ -> if (log().state(today) == null) mark(today, WorkoutLog.MINI) }
            .setNegativeButton("Mégse", null).show()
    }

    // ---------- a réteg ----------

    private fun open(s: Screen) {
        screen = s
        layer.removeAllViews()
        layer.keepScreenOn = s == Screen.RUN
        if (layer.visibility != View.VISIBLE) {
            layer.alpha = 0f
            layer.visibility = View.VISIBLE
            layer.animate().alpha(1f).setDuration(180).start()
        }
        onChange()
    }

    fun hide() {
        layer.animate().cancel()
        layer.keepScreenOn = false
        layer.visibility = View.GONE
        layer.removeAllViews()
        screen = Screen.NONE
        hideKeyboard()
        refresh()
        onChange()
    }

    /** Vissza gomb. true, ha a réteg kezelte. */
    fun back(): Boolean {
        if (!visible) return false
        when (screen) {
            Screen.RUN -> askQuit()
            Screen.LOG -> showPlan()
            Screen.FORM -> cancelForm()
            else -> hide()
        }
        return true
    }

    /** A futó edzéshez tér vissza (Home gomb vagy újraindulás után is). */
    fun reopen() { if (run != null) { if (!tickNow()) showRun() } }

    // ---------- mai edzés ----------

    private fun showPlan() {
        open(Screen.PLAN)
        val log = log()
        val full = log.state(LocalDate.now()) == WorkoutLog.FULL
        val n = if (full) log.total - 1 else log.total
        val kind = Workout.kindOf(n)
        header("REGGELI EDZÉS", "Bezár") { hide() }
        val body = scroll()
        body.addView(title(kind.title), lp(MATCH_PARENT))
        body.addView(label("${Workout.position(n)}. ${Workout.load(n)}.", 18f, fMed, MainActivity.MUTED).apply { setLineSpacing(0f, 1.15f) }, lp().apply { topMargin = dp(8) })
        if (full) body.addView(label("A mai már kész. Ha újra elindítod, az ráadás, nem számít bele.", 17f, fItal, MainActivity.GOLD), lp().apply { topMargin = dp(8) })
        if (kind == Workout.Kind.TEST) {
            for (t in Workout.TESTS) exercise(body, t.name, if (t.key == "plank") "Ameddig bírod, legfeljebb 3 perc" else "1 perc, számold a szabályos ismétléseket")
        } else {
            val levels = LinearLayout(act)
            Workout.LEVELS.forEachIndexed { i, s ->
                levels.addView(button(s, filled = i == level(), size = 16f) {
                    prefs.edit().putInt(LEVEL, i).apply(); showPlan()
                }.apply { isSelected = i == level() }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { if (i > 0) marginStart = dp(6) })
            }
            body.addView(levels, lp(MATCH_PARENT).apply { topMargin = dp(18); bottomMargin = dp(4) })
            for (e in Workout.exercises(kind)) exercise(body, e.name, e.hints[level()])
        }
        body.addView(label(Workout.WARNING, 16f, fItal, MainActivity.ROSE).apply { setLineSpacing(0f, 1.1f) }, lp().apply { topMargin = dp(18); bottomMargin = dp(12) })
        val foot = LinearLayout(act)
        foot.addView(button("Indítás, 15 perc", filled = true) { start() }, LinearLayout.LayoutParams(0, dp(56), 1.7f))
        foot.addView(button("Napló") { month = YearMonth.now(); showLog() }, LinearLayout.LayoutParams(0, dp(56), 1f).apply { marginStart = dp(8) })
        layer.addView(foot, lp(MATCH_PARENT).apply { topMargin = dp(12) })
    }

    private fun exercise(box: LinearLayout, name: String, hint: String) {
        box.addView(label(name, 24f, fMed, MainActivity.INK), lp(MATCH_PARENT).apply { topMargin = dp(16) })
        box.addView(label(hint, 17f, fMed, MainActivity.MUTED), lp(MATCH_PARENT).apply { topMargin = dp(4) })
    }

    // ---------- edzésóra ----------

    private lateinit var rPhase: TextView
    private lateinit var rName: TextView
    private lateinit var rClock: TextView
    private lateinit var rHint: TextView
    private lateinit var rNext: TextView
    private lateinit var rLeft: TextView
    private lateinit var rBar: View
    private lateinit var rRest: View
    private lateinit var rPause: TextView

    private fun save(r: WorkoutRun?) {
        run = r
        prefs.edit().apply { if (r == null) remove(RUN) else putString(RUN, r.encode()) }.apply()
    }

    private fun start() {
        val log = log()
        val today = LocalDate.now()
        val n = if (log.state(today) == WorkoutLog.FULL) log.total - 1 else log.total
        begin(WorkoutRun(n, level(), today.toString(), 0L, now(), boot()))
        beeper?.work(); buzz(300)
        showRun()
    }

    private fun begin(r: WorkoutRun) {
        steps = Workout.steps(r.n, r.level)
        save(r)
        lastStep = WorkoutRun.locate(steps, r.pos(now())).first
        lastTick = 0
        if (beeper == null) beeper = Beeper()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    /** Folyamat újraindulása vagy témaváltás után: folytatja, ahol a valódi idő szerint tart. */
    fun restore() {
        val r = WorkoutRun.decode(prefs.getString(RUN, null), now(), boot())
        if (r == null || (r.paused && r.day != LocalDate.now().toString())) { save(null); return }
        begin(r)
        if (!tickNow()) showRun()
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (closed || run == null) return
            if (!tickNow()) handler.postDelayed(this, 100)
        }
    }

    /** true, ha közben véget ért az edzés. */
    private fun tickNow(): Boolean {
        val r = run ?: return true
        val pos = r.pos(now())
        val (i, start) = WorkoutRun.locate(steps, pos)
        if (i >= steps.size) { finish(r); return true }
        val s = steps[i]
        val left = ((start + s.sec * 1000L - pos + 999) / 1000).toInt()
        if (!r.paused) {
            if (i != lastStep) {
                lastStep = i
                lastTick = 0
                if (s.phase == Workout.Phase.WORK) { beeper?.work(); buzz(300) } else { beeper?.rest(); buzz(120) }
            } else if (left in 1..3 && left != lastTick) {
                lastTick = left
                beeper?.tick()
            }
        }
        if (screen == Screen.RUN) paint(r, i, s, left, pos)
        return false
    }

    private fun showRun() {
        open(Screen.RUN)
        rPhase = label("", 17f, fSemi, MainActivity.MUTED).apply { gravity = Gravity.CENTER }
        layer.addView(rPhase, lp(MATCH_PARENT))
        layer.addView(View(act), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        rName = label("", 40f, fMed, MainActivity.INK).apply {
            gravity = Gravity.CENTER
            maxLines = 2
            setAutoSizeTextTypeUniformWithConfiguration(22, 40, 2, TypedValue.COMPLEX_UNIT_SP)
        }
        layer.addView(rName, LinearLayout.LayoutParams(MATCH_PARENT, dp(96)))
        rClock = label("", 160f, fMed, MainActivity.INK).apply {
            gravity = Gravity.CENTER
            fontFeatureSettings = "'lnum','tnum'"
            maxLines = 1
            setAutoSizeTextTypeUniformWithConfiguration(60, 160, 4, TypedValue.COMPLEX_UNIT_SP)
        }
        layer.addView(rClock, LinearLayout.LayoutParams(MATCH_PARENT, dp(190)))
        rHint = label("", 20f, fItal, MainActivity.MUTED).apply { gravity = Gravity.CENTER; minLines = 3; maxLines = 3; setLineSpacing(0f, 1.1f) }
        layer.addView(rHint, lp(MATCH_PARENT))
        layer.addView(View(act), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        rNext = label("", 20f, fMed, MainActivity.INK).apply { gravity = Gravity.CENTER; maxLines = 1; ellipsize = TextUtils.TruncateAt.END }
        layer.addView(rNext, lp(MATCH_PARENT))
        val bar = LinearLayout(act)
        rBar = View(act).apply { setBackgroundColor(MainActivity.GOLD) }
        rRest = View(act).apply { setBackgroundColor(MainActivity.RING) }
        bar.addView(rBar, LinearLayout.LayoutParams(0, MATCH_PARENT, 0f))
        bar.addView(rRest, LinearLayout.LayoutParams(0, MATCH_PARENT, 1f))
        layer.addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, dp(6)).apply { topMargin = dp(18) })
        rLeft = label("", 17f, fMed, MainActivity.MUTED).apply { gravity = Gravity.CENTER; fontFeatureSettings = "'lnum','tnum'" }
        layer.addView(rLeft, lp(MATCH_PARENT).apply { topMargin = dp(10) })
        rPause = button("Szünet", filled = true, size = 20f) { togglePause() }
        layer.addView(rPause, LinearLayout.LayoutParams(MATCH_PARENT, dp(60)).apply { topMargin = dp(22) })
        val foot = LinearLayout(act)
        foot.addView(button("Kilépés") { askQuit() }, LinearLayout.LayoutParams(0, dp(52), 1f))
        foot.addView(button("Következő") { skip() }, LinearLayout.LayoutParams(0, dp(52), 1f).apply { marginStart = dp(8) })
        layer.addView(foot, lp(MATCH_PARENT).apply { topMargin = dp(10) })
        tickNow()
    }

    private fun paint(r: WorkoutRun, i: Int, s: Workout.Step, left: Int, pos: Long) {
        fun set(t: TextView, v: String) { if (t.text.toString() != v) t.text = v }
        set(rPhase, when {
            s.round > 0 -> "${s.round}. kör a ${Workout.ROUNDS}-ból"
            s.phase == Workout.Phase.WARM -> "Bemelegítés"
            s.phase == Workout.Phase.COOL -> "Levezetés"
            else -> "Felmérő"
        })
        set(rName, s.name)
        set(rClock, "$left")
        rClock.setTextColor(if (s.phase == Workout.Phase.WORK) MainActivity.INK else MainActivity.MUTED2)
        // pihenőben a következő gyakorlat leírása többet ér
        val next = steps.getOrNull(i + 1)
        set(rHint, if (s.phase == Workout.Phase.REST && s.round > 0 && next != null && next.phase == Workout.Phase.WORK) next.hint else s.hint)
        set(rNext, next?.let { "Utána: ${it.name}" } ?: "Ez az utolsó")
        val total = steps.sumOf { it.sec }
        val rem = ((total * 1000L - pos + 999) / 1000).toInt().coerceAtLeast(0)
        set(rLeft, "még %d:%02d".format(rem / 60, rem % 60))
        // a csík másodpercenként egyszer lép, hogy ne rajzoljon fölöslegesen
        val key = "$i|$left|${r.paused}"
        if (rBar.tag == key) return
        rBar.tag = key
        val done = (pos / (total * 1000f)).coerceIn(0f, 1f)
        (rBar.layoutParams as LinearLayout.LayoutParams).weight = done
        (rRest.layoutParams as LinearLayout.LayoutParams).weight = 1f - done
        rBar.requestLayout()
        set(rPause, if (r.paused) "Folytatás" else "Szünet")
        layer.keepScreenOn = !r.paused
    }

    private fun togglePause() {
        val r = run ?: return
        save(if (r.paused) r.resume(now()) else r.pause(now()))
        tickNow()
    }

    private fun skip() {
        val r = run ?: return
        val pos = r.pos(now())
        val (i, start) = WorkoutRun.locate(steps, pos)
        if (i >= steps.size) return
        val end = start + steps[i].sec * 1000L
        val plank = Workout.kindOf(r.n) == Workout.Kind.TEST && steps[i].name == "Plank"
        val j = r.jump(end, now())
        save(if (plank) j.copy(plank = ((pos - start) / 1000).toInt()) else j)
        if (tickNow()) handler.removeCallbacks(ticker)
    }

    private fun askQuit() {
        if (run == null) { hide(); return }
        dialog().setTitle("Kilépsz?").setMessage("A mai nap nem lesz bepipálva.")
            .setPositiveButton("Kilépés") { _, _ -> if (run != null) { stop(); hide() } }
            .setNegativeButton("Folytatom", null).show()
    }

    private fun stop() {
        handler.removeCallbacks(ticker)
        save(null)
        handler.postDelayed({ if (run == null) { beeper?.release(); beeper = null } }, 1500)
    }

    private fun finish(r: WorkoutRun) {
        val day = LocalDate.parse(r.day)
        beeper?.done(); buzz(600)
        if (Workout.kindOf(r.n) == Workout.Kind.TEST) {
            // a futást az űrlap mentéséig megőrizzük, hogy egy megszakítás ne vigye el
            handler.removeCallbacks(ticker)
            showForm(day, if (r.plank >= 0) r.plank else Workout.PLANK_MAX)
        } else {
            stop()
            mark(day, WorkoutLog.FULL)
            showDone()
        }
    }

    private fun showDone() {
        open(Screen.DONE)
        val log = log()
        val today = LocalDate.now()
        layer.addView(View(act), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        layer.addView(ChevronView(act).apply { lit = log.litChevrons(today) }, LinearLayout.LayoutParams(dp(180), dp(194)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        layer.addView(label("Megvolt", 48f, fMed, MainActivity.INK).apply { gravity = Gravity.CENTER }, lp(MATCH_PARENT).apply { topMargin = dp(28) })
        layer.addView(label("${Workout.rank(log.total)}, ${log.streak(today)} nap", 22f, fItal, MainActivity.GOLD).apply { gravity = Gravity.CENTER }, lp(MATCH_PARENT).apply { topMargin = dp(10) })
        layer.addView(label("Holnap: ${Workout.kindOf(log.total).title}", 20f, fMed, MainActivity.MUTED).apply { gravity = Gravity.CENTER }, lp(MATCH_PARENT).apply { topMargin = dp(10) })
        layer.addView(View(act), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        layer.addView(button("Rendben", filled = true, size = 20f) { hide() }, LinearLayout.LayoutParams(MATCH_PARENT, dp(60)))
    }

    // ---------- felmérő űrlap ----------

    private fun showForm(day: LocalDate, plank: Int?) {
        open(Screen.FORM)
        formDay = day
        val old = tests()[day.toString()]
        header("FELMÉRŐ", "Mégse") { cancelForm() }
        val body = scroll()
        body.addView(title("Eredmények"), lp(MATCH_PARENT))
        val inputs = Workout.TESTS.map { t ->
            body.addView(label("${t.name} (${if (t.unit == "db") "darab" else "másodperc"})", 19f, fMed, MainActivity.MUTED), lp().apply { topMargin = dp(18) })
            val e = EditText(act).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                filters = arrayOf(InputFilter.LengthFilter(3))
                textSize = 28f
                typeface = fMed
                fontFeatureSettings = "'lnum'"
                setTextColor(MainActivity.INK)
                backgroundTintList = android.content.res.ColorStateList.valueOf(MainActivity.LINE)
                isSingleLine = true
                contentDescription = t.name
                val v = if (t.key == "plank" && plank != null) plank else old?.get(t.key)
                v?.let { setText("$it") }
            }
            body.addView(e, lp(MATCH_PARENT))
            t to e
        }
        layer.addView(button("Mentés", filled = true, size = 20f) {
            val vals = inputs.associate { (t, e) -> t.key to e.text.toString().toIntOrNull() }
            if (vals.values.any { it == null }) { toast("Mind a négy szám kell"); return@button }
            val all = tests() + (day.toString() to vals.mapValues { it.value!! })
            prefs.edit().putString(TESTS, WorkoutTests.encode(all)).apply()
            closeForm(day)
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(56)).apply { topMargin = dp(10) })
        if (old == null) layer.addView(label("Kész, eredmény nélkül", 18f, fMed, MainActivity.MUTED).apply {
            minHeight = dp(48); gravity = Gravity.CENTER; setOnClickListener { closeForm(day) }
        }, lp(MATCH_PARENT))
    }

    private fun closeForm(day: LocalDate) {
        val editing = log().state(day) == WorkoutLog.FULL && run == null
        hideKeyboard()
        if (run != null) stop()
        if (editing) { showLog(); return }
        mark(day, WorkoutLog.FULL)
        showDone()
    }

    private fun cancelForm() {
        val editing = log().state(formDay) == WorkoutLog.FULL && run == null
        if (run != null) stop()
        hideKeyboard()
        if (editing) showLog() else hide()
    }

    // ---------- napló: naptár és felmérők ----------

    private fun showLog() {
        open(Screen.LOG)
        val log = log()
        val today = LocalDate.now()
        header("NAPLÓ", "Vissza") { showPlan() }
        val body = scroll()
        body.addView(title(Workout.rank(log.total)), lp(MATCH_PARENT))
        body.addView(label("${log.total} teljes edzés, ${log.streak(today)} nap sorozat", 18f, fMed, MainActivity.MUTED), lp().apply { topMargin = dp(6) })

        val head = LinearLayout(act).apply { gravity = Gravity.CENTER_VERTICAL }
        fun arrow(s: String, says: String, d: Long) = label(s, 30f, fMed, MainActivity.INK).apply {
            gravity = Gravity.CENTER; contentDescription = says
            setOnClickListener { month = month.plusMonths(d); showLog() }
        }
        head.addView(arrow("‹", "Előző hónap", -1), LinearLayout.LayoutParams(dp(48), dp(48)))
        head.addView(label("${month.year}. ${MONTHS[month.monthValue - 1]}", 21f, fSemi, MainActivity.INK).apply { gravity = Gravity.CENTER; fontFeatureSettings = "'lnum'" }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        head.addView(arrow("›", "Következő hónap", 1).apply { if (month >= YearMonth.from(today)) { isEnabled = false; alpha = 0.25f } }, LinearLayout.LayoutParams(dp(48), dp(48)))
        body.addView(head, lp(MATCH_PARENT).apply { topMargin = dp(18) })

        val names = LinearLayout(act)
        for (d in listOf("H", "K", "Sze", "Cs", "P", "Szo", "V")) names.addView(label(d, 14f, fMed, MainActivity.MUTED2).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        body.addView(names, lp(MATCH_PARENT).apply { bottomMargin = dp(4) })
        val offset = month.atDay(1).dayOfWeek.value - 1
        for (w in 0 until (offset + month.lengthOfMonth() + 6) / 7) {
            val row = LinearLayout(act)
            for (c in 0 until 7) {
                val num = w * 7 + c - offset + 1
                val cell = FrameLayout(act)
                if (num in 1..month.lengthOfMonth()) dayCell(cell, month.atDay(num), log, today)
                row.addView(cell, LinearLayout.LayoutParams(0, dp(44), 1f))
            }
            body.addView(row, lp(MATCH_PARENT))
        }
        body.addView(label("Teli arany: teljes. Arany keret: 2 perces. Koppintásra vált: teljes, 2 perces, üres.", 16f, fItal, MainActivity.MUTED).apply { setLineSpacing(0f, 1.1f) }, lp().apply { topMargin = dp(10) })

        body.addView(label("FELMÉRŐK", 13f, fSemi, MainActivity.GOLD).apply { letterSpacing = 0.23f }, lp().apply { topMargin = dp(28) })
        val res = tests()
        if (res.isEmpty()) body.addView(label("A 6., a 24. és a 48. edzés felmérő. Itt látod majd egymás alatt, mennyit fejlődtél.", 17f, fMed, MainActivity.MUTED).apply { setLineSpacing(0f, 1.1f) }, lp().apply { topMargin = dp(10); bottomMargin = dp(20) })
        else {
            for (t in Workout.TESTS) {
                body.addView(label(t.name, 21f, fMed, MainActivity.INK), lp().apply { topMargin = dp(16); bottomMargin = dp(4) })
                val top = res.values.maxOf { it[t.key] ?: 0 }.coerceAtLeast(1)
                for ((d, r) in res) resultRow(body, LocalDate.parse(d), r[t.key] ?: 0, top, t.unit)
            }
            body.addView(label("Koppints egy sorra, ha javítanád.", 16f, fItal, MainActivity.MUTED), lp().apply { topMargin = dp(12); bottomMargin = dp(20) })
        }
    }

    private fun dayCell(cell: FrameLayout, d: LocalDate, log: WorkoutLog, today: LocalDate) {
        val s = log.state(d)
        val onGold = Color.parseColor(if (MainActivity.LIGHT) "#F4EFE9" else "#121214")
        val t = label("${d.dayOfMonth}", 18f, if (d == today) fSemi else fMed, when {
            d.isAfter(today) -> MainActivity.RING
            s == WorkoutLog.FULL -> onGold
            else -> MainActivity.INK
        }).apply {
            gravity = Gravity.CENTER
            fontFeatureSettings = "'lnum'"
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(if (s == WorkoutLog.FULL) MainActivity.GOLD else Color.TRANSPARENT)
                if (s == WorkoutLog.MINI) setStroke(dp(2), MainActivity.GOLD)
                else if (d == today && s == null) setStroke(dp(1), MainActivity.MUTED2)
            }
        }
        cell.addView(t, FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER))
        cell.contentDescription = "${MONTHS[d.monthValue - 1]} ${d.dayOfMonth}., ${when (s) { WorkoutLog.FULL -> "teljes edzés"; WorkoutLog.MINI -> "2 perces nap"; else -> "üres" }}"
        if (!d.isAfter(today)) cell.setOnClickListener {
            val y = (cell.parent.parent.parent as? ScrollView)?.scrollY ?: 0
            mark(d, WorkoutLog.nextState(s))
            showLog()
            scroller?.post { scroller?.scrollTo(0, y) }
        }
    }

    private fun resultRow(box: LinearLayout, d: LocalDate, v: Int, top: Int, unit: String) {
        val row = LinearLayout(act).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(36)
            setOnClickListener { showForm(d, null) }
        }
        row.addView(label("${d.year}. ${d.monthValue}. ${d.dayOfMonth}.", 15f, fMed, MainActivity.MUTED).apply { fontFeatureSettings = "'lnum','tnum'" }, LinearLayout.LayoutParams(dp(92), WRAP_CONTENT))
        val bar = LinearLayout(act)
        val f = v / top.toFloat()
        bar.addView(View(act).apply { setBackgroundColor(MainActivity.GOLD) }, LinearLayout.LayoutParams(0, MATCH_PARENT, f))
        bar.addView(View(act), LinearLayout.LayoutParams(0, MATCH_PARENT, 1f - f))
        row.addView(bar, LinearLayout.LayoutParams(0, dp(8), 1f))
        row.addView(label("$v $unit", 18f, fMed, MainActivity.INK).apply { gravity = Gravity.END; fontFeatureSettings = "'lnum'" }, LinearLayout.LayoutParams(dp(68), WRAP_CONTENT))
        box.addView(row, lp(MATCH_PARENT))
    }

    // ---------- segédek ----------

    fun close() {
        closed = true
        handler.removeCallbacksAndMessages(null)
        beeper?.release()
        beeper = null
    }

    private var scroller: ScrollView? = null

    private fun scroll(): LinearLayout {
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val s = ScrollView(act).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(box, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        scroller = s
        layer.addView(s, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        return box
    }

    private fun header(s: String, action: String, go: () -> Unit) {
        val row = LinearLayout(act).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(label(s, 13f, fSemi, MainActivity.GOLD).apply { letterSpacing = 0.23f }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        row.addView(label(action, 18f, fMed, MainActivity.MUTED).apply {
            minHeight = dp(48); gravity = Gravity.CENTER_VERTICAL or Gravity.END; setPadding(dp(16), 0, 0, 0); setOnClickListener { go() }
        }, lp())
        layer.addView(row, lp(MATCH_PARENT).apply { bottomMargin = dp(8) })
    }

    private fun title(s: String) = label(s, 44f, fMed, MainActivity.INK).apply {
        maxLines = 1
        setAutoSizeTextTypeUniformWithConfiguration(24, 44, 2, TypedValue.COMPLEX_UNIT_SP)
        minHeight = dp(56)
        maxHeight = dp(56)
        gravity = Gravity.CENTER_VERTICAL
    }

    private fun button(s: String, filled: Boolean = false, size: Float = 18f, go: () -> Unit): TextView =
        label(s, size, if (filled) fSemi else fMed, if (filled) Color.parseColor(if (MainActivity.LIGHT) "#F4EFE9" else "#121214") else MainActivity.BTN_TEXT).apply {
            gravity = Gravity.CENTER
            maxLines = 1
            background = GradientDrawable().apply {
                cornerRadius = dp(30).toFloat()
                setColor(if (filled) MainActivity.INK else Color.TRANSPARENT)
                if (!filled) setStroke(dp(1), MainActivity.BTN_STROKE)
            }
            setOnClickListener { go() }
        }

    private fun buzz(ms: Long) { try { vibrator?.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE)) } catch (_: Exception) {} }
    private fun toast(s: String) = Toast.makeText(act, s, Toast.LENGTH_SHORT).show()
    private fun dialog() = AlertDialog.Builder(act, android.R.style.Theme_DeviceDefault_Dialog_Alert)
    private fun hideKeyboard() {
        act.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(layer.windowToken, 0)
    }

    private fun label(s: String, sizeSp: Float, tf: Typeface, color: Int) = TextView(act).apply {
        text = s; textSize = sizeSp; typeface = tf; setTextColor(color); includeFontPadding = false
    }
    private fun lp(w: Int = WRAP_CONTENT) = LinearLayout.LayoutParams(w, WRAP_CONTENT)
    private fun dp(v: Int): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), act.resources.displayMetrics).toInt()
}
