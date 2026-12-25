package hu.miki.fokusz

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.bluetooth.BluetoothManager
import android.os.BatteryManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ContentUris
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.view.KeyEvent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.animation.ValueAnimator
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.view.animation.AccelerateDecelerateInterpolator
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import android.content.ClipData
import android.content.ClipboardManager
import org.json.JSONArray
import java.text.Collator
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class AppEntry(val label: String, val pkg: String, val component: ComponentName)

private data class Slot(val name: String, val packages: List<String>, val labelMatch: String? = null)

class MainActivity : Activity() {

    companion object {
        // téma-színek: induláskor a választott téma szerint töltődnek be
        var LIGHT = false
        var INK = Color.parseColor("#EDE6D8")
        var MUTED = Color.parseColor("#A8A193")
        var MUTED2 = Color.parseColor("#8E887C")
        var GOLD = Color.parseColor("#B89A5E")
        var LINE = Color.parseColor("#4A463F")
        var OVERLAY = Color.parseColor("#F2121214")
        var DIVIDER = Color.parseColor("#2E2B27")
        var HINT = Color.parseColor("#6E685E")
        var BTN_TEXT = Color.parseColor("#CFCAC2")
        var BTN_STROKE = Color.parseColor("#4A4A4A")
        var ROSE = Color.parseColor("#B5606B")
        var RING = Color.parseColor("#3A3631")
        var TICK = Color.parseColor("#5A554D")

        fun applyTheme(light: Boolean) {
            LIGHT = light
            fun c(dark: String, lightC: String) = Color.parseColor(if (light) lightC else dark)
            INK = c("#EDE6D8", "#1E1C19")
            MUTED = c("#A8A193", "#574F44")
            MUTED2 = c("#8E887C", "#6E665A")
            GOLD = c("#B89A5E", "#86621F")
            LINE = c("#4A463F", "#B8AE9C")
            OVERLAY = c("#F2121214", "#F4EFE9DE")
            DIVIDER = c("#2E2B27", "#D6CDBE")
            HINT = c("#6E685E", "#9E9585")
            BTN_TEXT = c("#CFCAC2", "#2C2925")
            BTN_STROKE = c("#4A4A4A", "#A39A8B")
            ROSE = c("#B5606B", "#9E3D4A")
            RING = c("#3A3631", "#CFC5B4")
            TICK = c("#5A554D", "#A89E8D")
        }
        val NIGHT = Color.parseColor("#0E0E0E")
        val NIGHT_INK = Color.parseColor("#D8D3CA")
        val NIGHT_MUTED = Color.parseColor("#9A958D")

        private val SLOTS = listOf(
            Slot("Telefon", listOf("com.samsung.android.dialer", "com.google.android.dialer", "com.android.dialer")),
            Slot("Üzenetek", listOf("com.samsung.android.messaging", "com.google.android.apps.messaging")),
            Slot("Naptár", listOf("com.google.android.calendar", "com.samsung.android.calendar")),
            Slot("Horizont", emptyList(), "horizont"),
            Slot("Waze", listOf("com.waze")),
            Slot("Claude", listOf("com.anthropic.claude"), "claude"),
        )

        private val DEFAULT_RESTRICTED = setOf(
            "com.instagram.android",
            "com.facebook.katana",
            "com.google.android.youtube",
            "com.zhiliaoapp.musically",
        )
        private const val PAUSE_SECONDS = 10
        private const val REQ_SAVE = 7201
        private const val REQ_LOAD = 7202
    }

    private lateinit var prefs: SharedPreferences
    private lateinit var fMed: Typeface
    private lateinit var fSemi: Typeface
    private lateinit var fItal: Typeface

    private lateinit var root: SwipeFrame
    private lateinit var home: LinearLayout
    private lateinit var drawer: LinearLayout
    private lateinit var drawerScroll: ScrollView
    private lateinit var drawerList: LinearLayout
    private lateinit var search: EditText
    private lateinit var csend: LinearLayout
    private lateinit var csendTime: TextView
    private lateinit var pause: LinearLayout
    private lateinit var pauseName: TextView
    private lateinit var pauseCount: TextView
    private lateinit var pauseOpen: TextView

    private lateinit var clock: ClockView
    private lateinit var dateText: TextView
    private lateinit var slotViews: List<TextView>
    private lateinit var eventText: TextView
    private lateinit var focusLabel: TextView
    private lateinit var sayingJp: TextView
    private lateinit var sayingHu: TextView
    private lateinit var note: LinearLayout
    private lateinit var noteInput: EditText
    private lateinit var noteList: LinearLayout
    private var nextEvent: NextEvent? = null
    private lateinit var seasonText: TextView
    private lateinit var dots: DotsView
    private lateinit var batteryText: TextView
    private lateinit var carChip: TextView
    private lateinit var car: LinearLayout
    private lateinit var greet: LinearLayout
    private lateinit var greetBox: LinearLayout
    private lateinit var breath: LinearLayout
    private lateinit var breathView: BreathView
    private lateinit var breathText: TextView
    private lateinit var breathCount: TextView
    private var breathAnim: ValueAnimator? = null
    private var breathLeft = 0
    private var breathThenFocus = 0
    private lateinit var panel: LinearLayout
    private lateinit var marketBox: LinearLayout
    private lateinit var marketStamp: TextView
    private lateinit var bookText: TextView
    private lateinit var bookSource: TextView
    private lateinit var bookAll: TextView
    private var bookOffset = 0
    private lateinit var playBtn: MediaButton
    private lateinit var mediaRow: LinearLayout
    private lateinit var sayingBox: LinearLayout
    private lateinit var dimLayer: View
    private lateinit var tintLayer: View
    private lateinit var glow: SeamGlow
    private lateinit var particles: SeasonParticles
    private lateinit var ripple: InkRipple
    private lateinit var sunArc: SunArcView
    private lateinit var afterText: TextView
    private var afterEvent: NextEvent? = null
    private var departure = false
    private var bookShown: BookNote? = null

    private var apps: List<AppEntry> = emptyList()
    private var drawerOpen = false
    private val handler = Handler(Looper.getMainLooper())
    private var pauseTarget: AppEntry? = null
    private var pauseLeft = 0

    private val focusTick = object : Runnable {
        override fun run() {
            refreshFocus()
            if (Focus.end(this@MainActivity) > 0) handler.postDelayed(this, 15_000)
        }
    }

    private val tick = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) = refreshTime()
    }
    private val carChanged = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) = updateCar()
    }

    // ---------- életciklus ----------

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("fokusz", MODE_PRIVATE)
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { th, ex ->
            try {
                prefs.edit().putString("crash_trace", android.util.Log.getStackTraceString(ex))
                    .putLong("crash_ver", appVersion()).commit()
            } catch (_: Throwable) {}
            previous?.uncaughtException(th, ex)
        }
        if (prefs.getLong("crash_ver", -1) != appVersion()) prefs.edit().remove("crash_trace").apply()
        prefs.getString("crash_trace", null)?.let { if (showCrashScreen(it)) return }
        applyTheme(wantLight())
        fMed = resources.getFont(R.font.cormorant_medium)
        fSemi = resources.getFont(R.font.cormorant_semibold)
        fItal = resources.getFont(R.font.cormorant_italic)

        window.setDecorFitsSystemWindows(false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT

        root = SwipeFrame(this)
        buildHome()
        buildDrawer()
        buildCsend()
        buildPause()
        buildNote()
        buildCar()
        buildGreet()
        buildBreath()
        workout = WorkoutUi(this, prefs, fMed, fSemi, fItal) { workoutChanged() }
        buildPanel()
        val full = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
        root.addView(home, full)
        glow = SeamGlow(this, Color.parseColor("#D6AA50"))
        particles = SeasonParticles(this).apply { active = { homeIdle() } }
        tintLayer = View(this)
        dimLayer = View(this).apply { setBackgroundColor(Color.BLACK); alpha = 0f }
        // a fény és a részecskék a kezdőképernyő mögé, a tónus és a halványítás elé kerül
        root.addView(BackdropView(this, LIGHT), 0, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(glow, 1, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(particles, 2, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        ripple = InkRipple(this, Color.parseColor("#D6AA50"))
        root.addView(ripple, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(tintLayer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(dimLayer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(drawer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(csend, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(note, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(panel, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(workout.layer, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(car, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(pause, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(breath, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        root.addView(greet, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        root.canSwipeUp = { homeIdle() }
        root.canSwipeDown = { !drawerOpen && pause.visibility != View.VISIBLE && note.visibility != View.VISIBLE && !workout.visible }
        root.canSwipeLeft = { homeIdle() || (panel.visibility == View.VISIBLE && !workout.visible) }
        root.canSwipeRight = { homeIdle() }
        root.onSwipeRight = { openPanel() }
        root.onSwipeUp = { openDrawer() }
        root.onSwipeDown = { expandNotifications() }
        root.onSwipeLeft = { if (panel.visibility == View.VISIBLE) hidePanel() else openNote() }

        root.setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars())
            val ime = insets.getInsets(WindowInsets.Type.ime())
            home.setPadding(dp(36), bars.top + dp(28), dp(36), bars.bottom + dp(32))
            car.setPadding(dp(36), bars.top + dp(56), dp(36), bars.bottom + dp(40))
            drawer.setPadding(dp(36), bars.top + dp(40), dp(36), maxOf(bars.bottom, ime.bottom) + dp(20))
            csend.setPadding(dp(36), bars.top + dp(96), dp(36), bars.bottom + dp(48))
            pause.setPadding(dp(36), bars.top + dp(48), dp(36), bars.bottom + dp(48))
            // nyitott billentyűzetnél összehúzódik, hogy a mentés gomb mindig látszódjon
            val typing = ime.bottom > bars.bottom
            note.setPadding(dp(36), bars.top + dp(if (typing) 16 else 56), dp(36), maxOf(bars.bottom, ime.bottom) + dp(if (typing) 10 else 24))
            noteInput.minLines = if (typing) 1 else 2
            noteInput.maxLines = if (typing) 3 else 5
            noteRecent.forEach { it.visibility = if (typing) View.GONE else View.VISIBLE }
            panel.setPadding(dp(36), bars.top + dp(56), dp(36), bars.bottom + dp(32))
            workout.layer.setPadding(dp(32), bars.top + dp(28), dp(32), maxOf(bars.bottom, ime.bottom) + dp(24))
            greet.setPadding(dp(36), bars.top + dp(56), dp(36), bars.bottom + dp(40))
            breath.setPadding(dp(36), bars.top + dp(56), dp(36), bars.bottom + dp(40))
            insets
        }
        setContentView(root)
        safe("panelWidget") { panelWidget.attach() }
        safe("focusRecover") { Focus.recover(this) }
        safe("workoutRestore") { workout.restore() }
        // a rendszersáv ikonjainak színe csak a felület elkészülte után állítható
        try {
            val bars = android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            window.insetsController?.setSystemBarsAppearance(if (LIGHT) bars else 0, bars)
        } catch (_: Throwable) {}
    }

    private var crashMode = false
    private val bg = java.util.concurrent.Executors.newSingleThreadExecutor()
    private var lastPauseAt = 0L
    private var drawerKey = ""
    private var squeezeSaying = false
    private var squeezeSeason = false

    private fun appVersion(): Long = try {
        packageManager.getPackageInfo(packageName, 0).longVersionCode
    } catch (_: Throwable) { 0L }

    override fun onResume() {
        super.onResume()
        if (crashMode) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(tick, filter, Context.RECEIVER_NOT_EXPORTED)
        else registerReceiver(tick, filter)
        val carFilter = IntentFilter("hu.miki.fokusz.CAR_CHANGED").apply {
            addAction(android.bluetooth.BluetoothHeadset.ACTION_CONNECTION_STATE_CHANGED)
            addAction(android.bluetooth.BluetoothA2dp.ACTION_CONNECTION_STATE_CHANGED)
            addAction(android.bluetooth.BluetoothAdapter.ACTION_STATE_CHANGED)
        }
        // exportált, mert a Bluetooth külön folyamatból küldi; csak újraellenőrzést indít
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(carChanged, carFilter, Context.RECEIVER_EXPORTED)
        else registerReceiver(carChanged, carFilter)
        if (apps.isEmpty()) loadApps() else loadAppsAsync()
        refreshSlots()
        refreshTime()
        refreshSaying()
        if (drawerOpen) renderDrawer()
        Weather.refreshIfStale(this) { runOnUiThread { refreshTime() } }
        checkUpdateDaily()
        // ami korábban nem ment ki az IRIS-be, most újra próbálja
        safe("irisFlush") { if (Iris.queue(this).isNotEmpty()) flushIris(tell = false) }
        askCalendarOnce()
        handler.removeCallbacks(focusTick)
        handler.post(focusTick)
        stoppedOnce = false
        safe("workoutResume") { workout.refresh() }
        if (!workout.visible) safe("greet") { maybeGreet() }
        safe("entrance") { playEntrance() }
    }

    /** Egy funkció hibája ne állítsa le a launchert: elkapjuk és megjegyezzük. */
    private inline fun safe(where: String, block: () -> Unit) {
        try { block() } catch (t: Throwable) {
            prefs.edit().putString("last_error", "$where: ${android.util.Log.getStackTraceString(t)}").apply()
        }
    }

    /** Ha az előző futás összeomlott, a hiba szövegét mutatjuk a felület helyett. */
    private fun showCrashScreen(trace: String): Boolean {
        val tv = TextView(this).apply {
            text = "A Fókusz legutóbb leállt.\nKüldj erről képernyőképet, és javítom.\n\n" + trace.take(3500)
            textSize = 12f
            setTextColor(Color.parseColor("#EDE6D8"))
            setPadding(dp(20), dp(8), dp(20), dp(20))
            setTextIsSelectable(true)
        }
        val retry = TextView(this).apply {
            text = "Újraindítás"
            textSize = 18f
            setTextColor(Color.parseColor("#B89A5E"))
            setPadding(dp(20), dp(60), dp(20), dp(16))
            setOnClickListener {
                prefs.edit().remove("crash_trace").commit()
                recreate()
            }
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#121214"))
            addView(retry)
            addView(ScrollView(this@MainActivity).apply { addView(tv) })
        }
        setContentView(box)
        crashMode = true
        return true
    }

    // ---------- vizuális effektek ----------

    private fun playEntrance() {
        val returning = lastPauseAt == 0L || System.currentTimeMillis() - lastPauseAt > 30_000L
        if (returning && shown("glow")) glow.pulse()
        glow.setShimmer(shown("shimmer"))
        val (rise, set) = Weather.sun(this)
        val nowMs = System.currentTimeMillis()
        particles.configure(Calendar.getInstance().get(Calendar.MONTH) + 1, Weather.code(this), nowMs < rise || nowMs > set)
        if (shown("particles")) particles.start() else particles.stop()
        particles.visibility = if (shown("particles")) View.VISIBLE else View.GONE
        if (returning && shown("ink") && homeIdle()) {
            for (i in 0 until home.childCount) {
                val v = home.getChildAt(i)
                v.animate().cancel()
                v.alpha = 0f
                v.translationY = dp(6).toFloat()
                v.animate().alpha(1f).translationY(0f).setStartDelay(i * 35L).setDuration(380)
                    .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
            }
        }
        if (prefs.getBoolean("enso_pending", false)) {
            prefs.edit().putBoolean("enso_pending", false).apply()
            if (shown("enso")) handler.postDelayed({ clock.playEnso() }, 500)
        }
    }

    /** Napszak-fény: reggel hűvösebb, délután meleg arany tónus a kezdőképernyőn. */
    private fun refreshSun() {
        sunArc.visibility = if (shown("sun")) View.VISIBLE else View.GONE
        val (rise, set) = Weather.sun(this)
        sunArc.rise = rise
        sunArc.set = set
        sunArc.invalidate()
    }

    // ---------- „Hogy ment?” ----------

    private fun refreshAfter() {
        val ok = checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        if (!(ok && shown("after"))) { applyAfter(null); return }
        bg.execute {
            val e = try { Agenda.recentlyEnded(this, 90 * 60_000L) } catch (_: Throwable) { null }
            runOnUiThread { safe("applyAfter") { applyAfter(e) } }
        }
    }

    private fun applyAfter(e: NextEvent?) {
        val done = prefs.getStringSet("after_done", emptySet()) ?: emptySet()
        afterEvent = e?.takeIf { "${it.id}:${it.end}" !in done }
        val a = afterEvent
        if (a == null) { afterText.visibility = View.GONE; rowsChanged(); return }
        val who = if (prefs.getBoolean("cal_discreet", false)) (a.location?.substringBefore(',') ?: "találkozó") else a.title
        afterText.text = "Hogy ment? · $who"
        afterText.visibility = View.VISIBLE
        rowsChanged()
    }

    private fun markAfterDone(e: NextEvent) {
        val done = (prefs.getStringSet("after_done", emptySet()) ?: emptySet()).toMutableSet()
        done.add("${e.id}:${e.end}")
        prefs.edit().putStringSet("after_done", done.toList().takeLast(40).toSet()).apply()
        afterText.visibility = View.GONE
        rowsChanged()
    }

    // ---------- téma ----------

    /** Világos téma kell-e most (a választás, illetve automatikus módban a napfény szerint). */
    private fun wantLight(): Boolean = when (prefs.getString("theme", "dark")) {
        "light" -> true
        "auto" -> {
            val (rise, set) = Weather.sun(this)
            val now = System.currentTimeMillis()
            now in (rise + 60 * 60_000L)..(set - 60 * 60_000L)
        }
        else -> false
    }

    private fun pickTheme() {
        val keys = arrayOf("dark", "light", "auto")
        val labels = arrayOf("Sötét (tus)", "Világos (washi papír)", "Automatikus (napközben világos)")
        val cur = keys.indexOf(prefs.getString("theme", "dark")).coerceAtLeast(0)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Téma")
            .setSingleChoiceItems(labels, cur) { dlg, w ->
                prefs.edit().putString("theme", keys[w]).apply()
                dlg.dismiss()
                switchThemeIfNeeded(force = true)
            }
            .show()
    }

    /** Ha a kívánt téma eltér a mostanitól: háttérkép csere és újraépítés. */
    private fun switchThemeIfNeeded(force: Boolean = false) {
        val light = wantLight()
        if (light == LIGHT && !force) return
        val res = if (light) R.drawable.wall_light else R.drawable.wall_dark
        val changed = light != LIGHT
        Thread {
            try {
                if (changed || force) {
                    android.app.WallpaperManager.getInstance(this)
                        .setResource(res, android.app.WallpaperManager.FLAG_SYSTEM)
                }
            } catch (_: Exception) {}
            runOnUiThread { if (changed) recreate() }
        }.start()
    }

    private fun pickFace() {
        val labels = arrayOf("Klasszikus", "Ecsetvonás", "Pontok", "Szöveges („negyed tíz”)")
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Számlap")
            .setSingleChoiceItems(labels, prefs.getInt("clock_face", 0)) { dlg, w ->
                prefs.edit().putInt("clock_face", w).apply()
                clock.face = w
                dlg.dismiss()
            }
            .show()
    }

    private fun refreshTint() {
        if (!shown("tint")) { tintLayer.setBackgroundColor(Color.TRANSPARENT); return }
        val c = Calendar.getInstance()
        val h = c.get(Calendar.HOUR_OF_DAY) + c.get(Calendar.MINUTE) / 60f
        fun bell(center: Float, width: Float) = (1f - kotlin.math.abs(h - center) / width).coerceIn(0f, 1f)
        val cool = bell(7.5f, 3f)   // 4:30–10:30
        val warm = bell(17f, 3f)    // 14:00–20:00
        val color = when {
            cool > 0f -> Color.argb((cool * 26).toInt(), 70, 95, 140)
            warm > 0f -> Color.argb((warm * 30).toInt(), 200, 150, 70)
            else -> Color.TRANSPARENT
        }
        tintLayer.setBackgroundColor(color)
    }

    override fun onDestroy() {
        bg.shutdownNow()
        carLink.close()
        if (::workout.isInitialized) workout.close()
        super.onDestroy()
    }

    override fun onPause() {
        if (crashMode) { super.onPause(); return }
        lastPauseAt = System.currentTimeMillis()
        particles.stop()
        glow.setShimmer(false)
        super.onPause()
        try { unregisterReceiver(tick) } catch (_: Exception) {}
        try { unregisterReceiver(carChanged) } catch (_: Exception) {}
        handler.removeCallbacks(focusTick)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (crashMode) return
        refreshEvent()
        if (requestCode == 6) irisPending?.let { callBack(it) }
        if (requestCode == 5) flushIris(tell = true)
        if (requestCode == 3 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) pickCar()
        if (requestCode == 4 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) showFavorites()
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        // Home gomb: vissza a tiszta kezdőképernyőre
        if (crashMode) return
        hidePause()
        hideNote()
        hidePanel()
        hideGreet()
        closeDrawer()
        // más appból visszatérve a futó edzés az első; a kezdőképernyőről nyomva félreteszi, de fut tovább
        if (workout.running && stoppedOnce) workout.reopen() else if (workout.visible) workout.hide()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (crashMode) return
        when {
            greet.visibility == View.VISIBLE -> hideGreet()
            breath.visibility == View.VISIBLE -> stopBreath(startFocus = false)
            pause.visibility == View.VISIBLE -> hidePause()
            car.visibility == View.VISIBLE -> Unit
            workout.visible -> workout.back()
            note.visibility == View.VISIBLE -> hideNote()
            panel.visibility == View.VISIBLE -> hidePanel()
            drawerOpen -> closeDrawer()
            else -> Unit // a kezdőképernyőről nincs hova visszalépni
        }
    }

    // ---------- kezdőképernyő ----------

    private fun buildHome() {
        home = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            setOnLongClickListener { showSettings(); true }
        }
        // tintacsepp az üres képernyő érintésére (a hosszú nyomás ugyanúgy működik)
        var tx = 0f; var ty = 0f; var tt = 0L
        home.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { tx = ev.x; ty = ev.y; tt = ev.eventTime }
                android.view.MotionEvent.ACTION_UP -> {
                    val still = kotlin.math.abs(ev.x - tx) < dp(10) && kotlin.math.abs(ev.y - ty) < dp(10)
                    if (still && ev.eventTime - tt < 400 && shown("ripple")) ripple.drop(ev.x, ev.y)
                }
            }
            false
        }

        seasonText = label("", 15f, fItal, MUTED2).apply {
            letterSpacing = 0.02f
            minHeight = dp(28)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { showSeason() }
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(seasonText, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        val media = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        mediaRow = media
        fun mbtn(kind: Int, key: Int, desc: String) = MediaButton(this, kind, MUTED).apply {
            contentDescription = desc
            isClickable = true
            setOnClickListener { mediaKey(key) }
            setOnLongClickListener { openSpotify(); true }
        }
        media.addView(mbtn(0, KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Előző szám"), LinearLayout.LayoutParams(dp(40), dp(40)))
        playBtn = mbtn(1, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Lejátszás vagy szünet")
        media.addView(playBtn, LinearLayout.LayoutParams(dp(40), dp(40)))
        media.addView(mbtn(3, KeyEvent.KEYCODE_MEDIA_NEXT, "Következő szám"), LinearLayout.LayoutParams(dp(40), dp(40)))
        topRow.addView(media, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT).apply { rightMargin = -dp(10) })
        home.addView(topRow, lp(MATCH_PARENT).apply { bottomMargin = dp(4) })

        clock = ClockView(this, GOLD).apply {
            face = prefs.getInt("clock_face", 0)
            textTypeface = fItal
            setOnClickListener { openClockApp() }
            setOnLongClickListener { showSettings(); true }
        }
        home.addView(clock, LinearLayout.LayoutParams(dp(148), dp(148)).apply { leftMargin = -dp(4) })

        dots = DotsView(this, GOLD).apply {
            contentDescription = "Fókusz-lánc a héten"
            setOnClickListener { showChain() }
        }
        val dotsRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        dotsRow.addView(dots, LinearLayout.LayoutParams(dp(104), dp(20)))
        sunArc = SunArcView(this).apply { contentDescription = "A nap útja ma" }
        dotsRow.addView(sunArc, LinearLayout.LayoutParams(dp(64), dp(22)).apply { leftMargin = dp(18) })
        home.addView(dotsRow, lp().apply { topMargin = dp(8) })

        dateText = label("", 19f, fItal, MUTED).apply { letterSpacing = 0.02f }
        home.addView(dateText, lp().apply { topMargin = dp(6) })

        eventText = label("", 17f, fItal, MUTED2).apply {
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            minHeight = dp(28)
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setOnClickListener { openEvent() }
            setOnLongClickListener { openCalendarApp(); true }
        }
        home.addView(eventText, lp(MATCH_PARENT).apply { topMargin = dp(2) })

        afterText = label("", 17f, fItal, GOLD).apply {
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            minHeight = dp(28)
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setOnClickListener { afterEvent?.let { e -> openNote(e) } }
            setOnLongClickListener { afterEvent?.let { markAfterDone(it) }; refreshAfter(); true }
        }
        home.addView(afterText, lp(MATCH_PARENT))

        batteryText = label("", 16f, fItal, ROSE).apply { visibility = View.GONE }
        home.addView(batteryText, lp().apply { topMargin = dp(2) })

        // csak jelzi, hogy itt az autó; a felület koppintásra nyílik, magától soha
        carChip = label("", 17f, fMed, GOLD).apply {
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            minHeight = dp(40)
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setOnClickListener { Car.activate(this@MainActivity, System.currentTimeMillis()); updateCar() }
            setOnLongClickListener { carMenu(); true }
        }
        home.addView(carChip, lp(MATCH_PARENT))

        workoutChip = label("Az edzés fut ›", 17f, fMed, GOLD).apply {
            minHeight = dp(40)
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setOnClickListener { workout.reopen() }
        }
        home.addView(workoutChip, lp(MATCH_PARENT))

        home.addView(View(this).apply { setBackgroundColor(GOLD) },
            LinearLayout.LayoutParams(dp(40), dp(1)).apply { topMargin = dp(16); bottomMargin = dp(10) })

        slotViews = SLOTS.indices.map { i ->
            label("", 29f, fMed, INK).apply {
                minHeight = dp(44)
                gravity = Gravity.CENTER_VERTICAL
                setOnClickListener { launchSlot(i) }
                setOnLongClickListener { if (i == 0) showFavorites() else pickForSlot(i); true }
            }
        }
        slotViews.forEach { home.addView(it, lp()) }

        home.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        focusLabel = label("FÓKUSZ · BE", 13f, fSemi, GOLD).apply {
            letterSpacing = 0.23f
            minHeight = dp(34)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { focusMenu() }
        }
        home.addView(focusLabel, lp())

        val saying = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            isClickable = true
            setOnClickListener { showSaying() }
        }
        sayingBox = saying
        sayingJp = label("", 17f, Typeface.create(Typeface.SERIF, Typeface.NORMAL), GOLD)
        sayingHu = label("", 16f, fItal, MUTED)
        saying.addView(sayingJp, lp())
        saying.addView(sayingHu, lp().apply { topMargin = dp(4) })
        home.addView(saying, lp(MATCH_PARENT).apply { topMargin = dp(2) })

        // ha kis képernyőn így sem fér ki, a kevésbé fontos sorok kimaradnak
        home.viewTreeObserver.addOnGlobalLayoutListener {
            val limit = home.height - home.paddingBottom
            val last = (home.childCount - 1 downTo 0).map { home.getChildAt(it) }.firstOrNull { it.visibility == View.VISIBLE }
            if (last != null && last.bottom > limit) {
                when {
                    sayingBox.visibility == View.VISIBLE -> { squeezeSaying = true; sayingBox.visibility = View.GONE }
                    seasonText.visibility == View.VISIBLE -> { squeezeSeason = true; seasonText.visibility = View.INVISIBLE }
                }
            }
        }

    }

    private fun homeIdle() = !drawerOpen && csend.visibility != View.VISIBLE && car.visibility != View.VISIBLE &&
        !workout.visible && greet.visibility != View.VISIBLE && breath.visibility != View.VISIBLE &&
        pause.visibility != View.VISIBLE && note.visibility != View.VISIBLE && panel.visibility != View.VISIBLE

    // ---------- naptár ----------

    private fun askCalendarOnce() {
        if (checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED) return
        if (prefs.getBoolean("cal_asked", false)) return
        prefs.edit().putBoolean("cal_asked", true).apply()
        requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), 1)
    }

    private fun refreshEvent() {
        val ok = checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        if (!(ok && shown("event"))) { nextEvent = null; applyEvent(); return }
        bg.execute {
            val e = try { Agenda.next(this) } catch (_: Throwable) { null }
            runOnUiThread { nextEvent = e; safe("applyEvent") { applyEvent() } }
        }
    }

    private fun applyEvent() {
        val e = nextEvent
        departure = false
        if (e == null) {
            eventText.visibility = View.GONE
            rowsChanged()
            return
        }
        val now = System.currentTimeMillis()
        val place = e.location?.substringBefore(',')?.trim()
        if (place != null && e.begin > now && e.begin - now <= 30 * 60_000L) {
            departure = true
            val hm = SimpleDateFormat("H:mm", Locale("hu")).format(Date(e.begin))
            eventText.text = "Indulás: $hm · $place  →"
            eventText.setTextColor(GOLD)
        } else {
            eventText.text = Agenda.format(e, prefs.getBoolean("cal_discreet", false))
            eventText.setTextColor(MUTED2)
        }
        eventText.visibility = View.VISIBLE
        rowsChanged()
    }

    /** Navigáció a következő esemény helyszínére (Waze, ha van). */
    private fun navigateToEvent() {
        val loc = nextEvent?.location ?: return
        val q = Uri.encode(loc)
        val waze = Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?q=$q&navigate=yes"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (apps.any { it.pkg == "com.waze" }) waze.setPackage("com.waze")
        try { startActivity(waze) } catch (_: Exception) {
            safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$q")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun openCalendarApp() {
        val entry = apps.firstOrNull { it.pkg == "com.google.android.calendar" }
            ?: apps.firstOrNull { it.pkg == "com.samsung.android.calendar" }
        if (entry != null) launch(entry, bypassPause = true) else launchSlot(2)
    }

    private fun openEvent() {
        if (departure) { navigateToEvent(); return }
        val e = nextEvent ?: return
        val i = Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, e.id))
            .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, e.begin)
            .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, e.end)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (apps.any { it.pkg == "com.google.android.calendar" }) i.setPackage("com.google.android.calendar")
        try { startActivity(i) } catch (_: Exception) { i.setPackage(null); safeStart(i) }
    }

    // ---------- japán gondolat ----------

    private fun refreshSaying() {
        val s = Sayings.today()
        sayingJp.text = s.jp
        sayingHu.text = s.hu
    }

    private fun showSaying() {
        val s = Sayings.today()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("${s.jp}  ·  ${s.reading}")
            .setMessage("${s.hu}\n\n${s.note}")
            .setPositiveButton("Rendben", null)
            .show()
    }

    // ---------- fókusz-időzítő ----------

    private fun refreshFocus() {
        val end = Focus.end(this)
        clock.focusEnd = end
        if (end == 0L && prefs.getBoolean("enso_pending", false) && homeIdle()) {
            prefs.edit().putBoolean("enso_pending", false).apply()
            if (shown("enso")) clock.playEnso()
        }
        focusLabel.text = if (end > 0) {
            val left = ((end - System.currentTimeMillis() + 59_999) / 60_000).toInt()
            "FÓKUSZ · $left PERC"
        } else "FÓKUSZ · BE"
    }

    private fun focusMenu() {
        val end = Focus.end(this)
        val dlg = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
        if (end > 0) {
            val left = ((end - System.currentTimeMillis() + 59_999) / 60_000).toInt()
            dlg.setTitle("Még $left perc")
                .setItems(arrayOf("Folytatom", "Befejezem most")) { _, which ->
                    if (which == 1) { Focus.stop(this); refreshFocus() }
                }
        } else {
            dlg.setTitle("Mélymunka-blokk")
                .setItems(arrayOf("25 perc", "50 perc", "1 perc légzés, utána 25 perc", "Csak 1 perc légzés")) { _, which ->
                    when (which) {
                        0 -> startFocus(25)
                        1 -> startFocus(50)
                        2 -> startBreath(thenFocus = 25)
                        3 -> startBreath(thenFocus = 0)
                    }
                }
        }
        dlg.show()
    }

    private fun startFocus(minutes: Int) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 2)
        Focus.start(this, minutes)
        handler.removeCallbacks(focusTick)
        handler.post(focusTick)
    }

    // ---------- egy perc légzés ----------

    private fun buildBreath() {
        breath = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(NIGHT)
            visibility = View.GONE
            isClickable = true
        }
        breath.addView(label("LÉGZÉS", 13f, fSemi, GOLD).apply { letterSpacing = 0.23f }, lp())
        breath.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        breathView = BreathView(this, GOLD)
        breath.addView(breathView, LinearLayout.LayoutParams(dp(260), dp(260)))
        breathText = label("", 30f, fItal, NIGHT_INK)
        breath.addView(breathText, lp().apply { topMargin = dp(36) })
        breathCount = label("", 18f, fMed, NIGHT_MUTED)
        breath.addView(breathCount, lp().apply { topMargin = dp(10) })
        breath.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        breath.addView(label("Kihagyom", 18f, fMed, NIGHT_MUTED).apply {
            minHeight = dp(48)
            gravity = Gravity.CENTER
            setPadding(dp(24), 0, dp(24), 0)
            setOnClickListener { stopBreath(startFocus = true) }
        }, lp())
    }

    private val breathTick = object : Runnable {
        override fun run() {
            breathLeft -= 1
            breathCount.text = "$breathLeft mp"
            if (breathLeft <= 0) stopBreath(startFocus = true) else handler.postDelayed(this, 1000)
        }
    }

    private fun startBreath(thenFocus: Int) {
        breathThenFocus = thenFocus
        breathLeft = 60
        breathCount.text = "60 mp"
        breathText.text = "Belégzés…"
        breath.visibility = View.VISIBLE
        breathAnim?.cancel()
        breathAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 4000
            repeatMode = ValueAnimator.REVERSE
            repeatCount = ValueAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
            var inhale = true
            addUpdateListener { breathView.phase = it.animatedValue as Float }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationRepeat(animation: android.animation.Animator) {
                    inhale = !inhale
                    breathText.text = if (inhale) "Belégzés…" else "Kilégzés…"
                }
            })
            start()
        }
        handler.removeCallbacks(breathTick)
        handler.postDelayed(breathTick, 1000)
    }

    private fun stopBreath(startFocus: Boolean) {
        if (breath.visibility != View.VISIBLE) return
        handler.removeCallbacks(breathTick)
        breathAnim?.cancel()
        breathAnim = null
        breath.visibility = View.GONE
        if (startFocus && breathThenFocus > 0) startFocus(breathThenFocus)
        breathThenFocus = 0
    }

    // ---------- reggeli és esti kép ----------

    private fun buildGreet() {
        greet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(OVERLAY)
            visibility = View.GONE
            isClickable = true
            setOnClickListener { hideGreet() }
        }
        greet.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        greetBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        greet.addView(greetBox, lp(MATCH_PARENT))
        greet.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1.4f))
        greet.addView(label("Koppints a folytatáshoz", 15f, fItal, MUTED2), lp())
    }

    private fun greetLine(text: String, size: Float, tf: Typeface, color: Int, top: Int) {
        greetBox.addView(label(text, size, tf, color).apply { setLineSpacing(0f, 1.15f) }, lp(MATCH_PARENT).apply { topMargin = dp(top) })
    }

    private fun maybeGreet() {
        if (greet.visibility == View.VISIBLE) return
        if (csend.visibility == View.VISIBLE || car.visibility == View.VISIBLE) return
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        when {
            hour in 5..10 && prefs.getString("greet_morning", null) != today -> {
                prefs.edit().putString("greet_morning", today).apply()
                showGreet(evening = false)
            }
            hour in 20..23 && prefs.getString("greet_evening", null) != today -> {
                prefs.edit().putString("greet_evening", today).apply()
                showGreet(evening = true)
            }
        }
    }

    private fun showGreet(evening: Boolean) {
        greetBox.removeAllViews()
        val discreet = prefs.getBoolean("cal_discreet", false)
        val calOk = checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
        val (season, _) = Season.now()
        val saying = Sayings.today()
        greetLine("${season.jp} · ${season.hu}", 15f, fItal, MUTED2, 0)
        if (!evening) {
            greetLine("Jó reggelt, Miki.", 40f, fItal, INK, 14)
            val cal = Calendar.getInstance()
            if (cal.get(Calendar.MONTH) + 1 == season.month && cal.get(Calendar.DAY_OF_MONTH) == season.day) {
                greetLine("Ma új évszak kezdődik", 13f, fSemi, GOLD, 18)
                greetLine("${season.jp}  ${season.hu}", 30f, Typeface.create(Typeface.SERIF, Typeface.NORMAL), GOLD, 6)
                greetLine(season.reading, 16f, fItal, MUTED, 2)
            }
            Weather.cached(this)?.let { greetLine("Most $it", 20f, fMed, MUTED, 12) }
            greetBox.addView(View(this).apply { setBackgroundColor(GOLD) },
                LinearLayout.LayoutParams(dp(40), dp(1)).apply { topMargin = dp(28); bottomMargin = dp(24) })
            val (_, end) = Agenda.dayBounds(0)
            val first = if (calOk) Agenda.between(this, System.currentTimeMillis(), end) else null
            greetLine(first?.let { "Első: ${Agenda.short(it, discreet)}" } ?: "Ma nincs naptárbejegyzés.", 21f, fMed, INK, 0)
        } else {
            greetLine("Jó estét, Miki.", 40f, fItal, INK, 14)
            val (week, todayIdx) = Chain.week(this)
            greetLine(
                if (week[todayIdx]) "A mai pötty arany. Szép munka." else "A mai pötty üres maradt. Holnap újra.",
                20f, fMed, MUTED, 12,
            )
            greetBox.addView(View(this).apply { setBackgroundColor(GOLD) },
                LinearLayout.LayoutParams(dp(40), dp(1)).apply { topMargin = dp(28); bottomMargin = dp(24) })
            val (start, end) = Agenda.dayBounds(1)
            val first = if (calOk) Agenda.between(this, start, end) else null
            greetLine(first?.let { "Holnap első: ${Agenda.short(it, discreet)}" } ?: "Holnapra nincs naptárbejegyzés.", 21f, fMed, INK, 0)
            Weather.tomorrow(this)?.let { greetLine("Holnap: $it", 20f, fMed, MUTED, 10) }
            val alarm = getSystemService(android.app.AlarmManager::class.java)?.nextAlarmClock?.triggerTime
            val alarmText = if (alarm != null && alarm - System.currentTimeMillis() < 24 * 60 * 60_000L)
                "Ébresztő: " + SimpleDateFormat("H:mm", Locale("hu")).format(Date(alarm))
            else "Nincs ébresztő beállítva · koppints ide"
            greetBox.addView(label(alarmText, 20f, fMed, if (alarm != null) INK else GOLD).apply {
                minHeight = dp(40)
                gravity = Gravity.CENTER_VERTICAL
                setOnClickListener {
                    hideGreet()
                    safeStart(Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            }, lp(MATCH_PARENT).apply { topMargin = dp(10) })
            if (Calendar.getInstance().get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY && calOk) weekPreview()
        }
        greetLine(saying.jp, 18f, Typeface.create(Typeface.SERIF, Typeface.NORMAL), GOLD, 36)
        greetLine(saying.hu, 18f, fItal, MUTED, 4)

        greet.alpha = 0f
        greet.visibility = View.VISIBLE
        greet.animate().alpha(1f).setDuration(300).withLayer().start()
        handler.removeCallbacks(autoHideGreet)
        handler.postDelayed(autoHideGreet, 25_000)
    }

    /** Vasárnap esti hét-előzetes: hány esemény jön, melyik nap a legsűrűbb, mennyi arany pötty volt. */
    private fun weekPreview() {
        val names = arrayOf("hétfő", "kedd", "szerda", "csütörtök", "péntek", "szombat", "vasárnap")
        val counts = IntArray(7)
        for (d in 0 until 7) {
            val (s0, e0) = Agenda.dayBounds(d + 1)
            counts[d] = Agenda.begins(this, s0, e0).size
        }
        val total = counts.sum()
        val gold = Chain.week(this).first.count { it }
        greetBox.addView(View(this).apply { setBackgroundColor(DIVIDER) },
            LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { topMargin = dp(24); bottomMargin = dp(16) })
        greetLine("JÖVŐ HÉT", 13f, fSemi, GOLD, 0)
        if (total == 0) {
            greetLine("Még nincs naptárbejegyzés.", 19f, fMed, MUTED, 8)
        } else {
            val busiest = counts.indices.maxByOrNull { counts[it] } ?: 0
            greetLine("$total esemény · a legsűrűbb: ${names[busiest]} (${counts[busiest]})", 19f, fMed, INK, 8)
        }
        greetLine("Ezen a héten $gold arany pötty.", 17f, fItal, MUTED, 6)
    }

    private val autoHideGreet = Runnable { hideGreet() }

    private fun hideGreet() {
        handler.removeCallbacks(autoHideGreet)
        if (greet.visibility != View.VISIBLE) return
        greet.animate().alpha(0f).setDuration(400).withLayer().withEndAction { greet.visibility = View.GONE }.start()
    }

    // ---------- kedvenc hívások ----------

    private fun showFavorites() {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE), 4)
            return
        }
        data class Fav(val id: Long, val name: String, val number: String, val primary: Boolean)
        val favs = mutableListOf<Fav>()
        try {
            contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(
                    ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                    ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                    ContactsContract.CommonDataKinds.Phone.NUMBER,
                    ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY,
                ),
                "${ContactsContract.CommonDataKinds.Phone.STARRED} = 1",
                null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC",
            )?.use { c ->
                while (c.moveToNext()) {
                    favs.add(Fav(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "", c.getInt(3) == 1))
                }
            }
        } catch (_: Exception) {}
        val unique = favs.filter { it.number.isNotBlank() }
            .groupBy { it.id }
            .map { (_, list) -> list.firstOrNull { it.primary } ?: list.first() }
            .take(8)

        if (unique.isEmpty()) {
            AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Nincs kedvenc névjegy")
                .setMessage("A Névjegyek appban jelöld csillaggal azokat, akiket gyakran hívsz, és itt megjelennek.")
                .setPositiveButton("Telefon") { _, _ -> launchSlot(0) }
                .setNeutralButton("Más app ide…") { _, _ -> pickForSlot(0) }
                .setNegativeButton("Rendben", null)
                .show()
            return
        }
        val names = unique.map { it.name }
        val items = (names + "Telefon megnyitása" + "Más app erre a helyre…").toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Kedvencek")
            .setItems(items) { _, which ->
                when {
                    which < unique.size -> call(unique[which].number)
                    which == unique.size -> launchSlot(0)
                    else -> pickForSlot(0)
                }
            }
            .show()
    }

    private fun call(number: String) {
        val uri = Uri.parse("tel:" + Uri.encode(number))
        val canCall = checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED
        safeStart(Intent(if (canCall) Intent.ACTION_CALL else Intent.ACTION_DIAL, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    // ---------- bal panel: piac + könyves gondolatok ----------

    private fun buildPanel() {
        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ColorDrawable(OVERLAY)
            visibility = View.GONE
            isClickable = true
        }
        // a panel tartalma görgethető; a gombsor lent marad
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(body, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        panel.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        // widget-hely legfelül (pl. Claude „Reggeli hírek”)
        widgetLabel = label("+ WIDGET", 13f, fSemi, MUTED2).apply {
            letterSpacing = 0.23f
            minHeight = dp(32)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { if (!panelWidget.attached) panelWidget.pick() }
            setOnLongClickListener { widgetMenu(); true }
        }
        body.addView(widgetLabel, lp())
        val slot = FrameLayout(this).apply { visibility = View.GONE }
        body.addView(slot, lp(MATCH_PARENT).apply { topMargin = dp(8) })
        widgetDivider = View(this).apply { setBackgroundColor(DIVIDER) }
        body.addView(widgetDivider, LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { topMargin = dp(20); bottomMargin = dp(24) })
        panelWidget = PanelWidget(this, slot, 250) { name ->
            if (name == null) {
                widgetLabel.text = "+ WIDGET"
                widgetLabel.setTextColor(MUTED2)
            } else {
                widgetLabel.text = name.uppercase()
                widgetLabel.setTextColor(GOLD)
            }
        }

        // IRIS: mai visszahívások, a widget-hely alatt
        irisCard = IrisCard(this, prefs, fMed, fSemi, fItal, { callBack(it) }, { flushIris(tell = true) }, { irisHelp() })
        body.addView(irisCard.view, lp(MATCH_PARENT))
        irisDivider = View(this).apply { setBackgroundColor(DIVIDER) }
        body.addView(irisDivider, LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { topMargin = dp(20); bottomMargin = dp(24) })

        // reggeli edzés: a hírek és a piac között
        body.addView(workout.card, lp(MATCH_PARENT))
        workoutDivider = View(this).apply { setBackgroundColor(DIVIDER) }
        body.addView(workoutDivider, LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { topMargin = dp(24); bottomMargin = dp(24) })

        body.addView(label("PIAC", 13f, fSemi, GOLD).apply {
            letterSpacing = 0.23f
            minHeight = dp(32)
            gravity = Gravity.CENTER_VERTICAL
            setOnLongClickListener { editTickers(); true }
        }, lp())
        marketBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        body.addView(marketBox, lp(MATCH_PARENT).apply { topMargin = dp(8) })
        marketStamp = label("", 14f, fItal, MUTED2).apply {
            minHeight = dp(40)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener {
                marketStamp.text = "frissítés…"
                Market.refresh(this@MainActivity, force = true) { runOnUiThread { renderMarket() } }
            }
        }
        body.addView(marketStamp, lp(MATCH_PARENT).apply { topMargin = dp(4) })

        body.addView(View(this).apply { setBackgroundColor(DIVIDER) },
            LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { topMargin = dp(20); bottomMargin = dp(24) })

        body.addView(label("OLVASMÁNY", 13f, fSemi, GOLD).apply { letterSpacing = 0.23f }, lp())
        bookText = label("", 23f, fItal, INK).apply {
            setLineSpacing(0f, 1.2f)
            setOnClickListener { bookOffset++; renderBook() }
            setOnLongClickListener { bookShown?.let { removeBookNote(it) }; true }
        }
        body.addView(bookText, lp(MATCH_PARENT).apply { topMargin = dp(16) })
        bookSource = label("", 16f, fMed, MUTED)
        body.addView(bookSource, lp(MATCH_PARENT).apply { topMargin = dp(12) })

        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(label("+ Új gondolat", 18f, fMed, INK).apply {
            minHeight = dp(48)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { addBookNote() }
        }, lp())
        actions.addView(View(this), LinearLayout.LayoutParams(0, 1, 1f))
        bookAll = label("", 18f, fMed, MUTED).apply {
            minHeight = dp(48)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { listBookNotes() }
        }
        actions.addView(bookAll, lp())
        panel.addView(actions, lp(MATCH_PARENT))
    }

    private lateinit var irisCard: IrisCard
    private lateinit var irisDivider: View
    private var irisRetry = 0
    private var irisPending: IrisCall? = null

    /** Névjegy név szerint: egy találatnál hívás, többnél választó, különben a tárcsázó. */
    private fun callBack(c: IrisCall) {
        if (checkSelfPermission(Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED && irisPending?.id != c.id) {
            irisPending = c
            requestPermissions(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE), 6)
            return
        }
        irisPending = null
        data class Hit(val contact: Long, val name: String, val number: String, val primary: Boolean)
        val all = ArrayList<Hit>()
        try {
            contentResolver.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI, arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID, ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
                ContactsContract.CommonDataKinds.Phone.NUMBER, ContactsContract.CommonDataKinds.Phone.IS_SUPER_PRIMARY), null, null,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC")?.use {
                while (it.moveToNext()) if (!it.getString(2).isNullOrBlank()) all += Hit(it.getLong(0), it.getString(1) ?: "", it.getString(2), it.getInt(3) == 1)
            }
        } catch (_: Exception) {}
        val hits = IrisState.match(all, c.name) { it.name }.groupBy { it.contact }.values.flatMap { l ->
            l.firstOrNull { it.primary }?.let { listOf(it) } ?: l.distinctBy { it.number.filter { ch -> ch.isDigit() }.takeLast(9) }
        }.distinctBy { fold(it.name) + it.number.filter { ch -> ch.isDigit() }.takeLast(9) }
        when (hits.size) {
            0 -> { toast("Nincs ilyen névjegy: ${c.name}"); irisCard.ask(c); safeStart(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            1 -> { irisCard.ask(c); call(hits[0].number) }
            else -> AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                .setTitle("Melyik ${c.name}?")
                .setItems(hits.map { "${it.name} · ${it.number}" }.toTypedArray()) { _, i -> irisCard.ask(c); call(hits[i].number) }
                .setNegativeButton("Mégse", null).show()
        }
    }

    private lateinit var workout: WorkoutUi
    private lateinit var workoutDivider: View
    private lateinit var workoutChip: TextView
    private var stoppedOnce = false

    /** A félretett, de futó edzés egy arany sorral jelzi magát a kezdőképernyőn. */
    private fun workoutChanged() {
        if (!::workout.isInitialized || !::workoutChip.isInitialized) return
        workoutChip.visibility = if (workout.running && !workout.visible) View.VISIBLE else View.GONE
        rowsChanged()
    }

    private lateinit var panelWidget: PanelWidget
    private lateinit var widgetLabel: TextView
    private lateinit var widgetDivider: View

    private fun widgetMenu() {
        if (panelWidget.currentId < 0) { panelWidget.pick(); return }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Panel-widget")
            .setItems(arrayOf("Felirat átnevezése", "Csere másikra", "Eltávolítás")) { _, i ->
                when (i) { 0 -> renameWidget(); 1 -> panelWidget.pick(); else -> panelWidget.remove() }
            }
            .setNegativeButton("Mégse", null)
            .show()
    }

    private fun renameWidget() {
        val input = EditText(this).apply { setText(panelWidget.title); isSingleLine = true; setSelection(text.length) }
        val box = FrameLayout(this).apply { setPadding(dp(24), dp(8), dp(24), 0); addView(input) }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Felirat")
            .setView(box)
            .setPositiveButton("Mentés") { _, _ -> panelWidget.rename(input.text.toString()) }
            .setNegativeButton("Mégse", null)
            .show()
    }

    // ---------- mentés, visszaállítás, frissítés ----------

    private fun backupMenu() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Mentés és visszaállítás")
            .setItems(arrayOf("Mentés fájlba", "Visszaállítás fájlból")) { _, i ->
                val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                val intent = if (i == 0) Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/json")
                    .putExtra(Intent.EXTRA_TITLE, "fokusz-mentes-$day.json")
                else Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*")
                try { startActivityForResult(intent.addCategory(Intent.CATEGORY_OPENABLE), if (i == 0) REQ_SAVE else REQ_LOAD) }
                catch (_: Exception) { toast("Nem nyílt meg a fájlválasztó") }
            }
            .setNegativeButton("Mégse", null)
            .show()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun saveBackup(uri: Uri) = try {
        contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Backup.export(prefs).toByteArray()) }
        toast("Mentés kész")
    } catch (_: Exception) { toast("Nem sikerült a mentés") }

    private fun loadBackup(uri: Uri) {
        val text = try { contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }.also { Backup.decode(it) } }
        catch (_: Exception) { toast("Ez nem Fókusz-mentés, semmi nem változott"); return }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Visszaállítod?")
            .setMessage("A mostani jegyzeteid, gondolataid és beállításaid helyére a fájlban lévők kerülnek.")
            .setPositiveButton("Visszaállítás") { _, _ ->
                try { Backup.import(prefs, text); toast("Visszaállítva"); recreate() }
                catch (_: Exception) { toast("Nem sikerült a visszaállítás") }
            }
            .setNegativeButton("Mégse", null)
            .show()
    }

    private fun versionName(): String = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "" } catch (_: Exception) { "" }

    /** A már ismert újabb verzió, ha van. */
    private fun knownUpdate(): String? =
        prefs.getString("update_latest", null)?.takeIf { Update.build(it) > Update.build(versionName()) }

    /** Naponta egyszer, csendben; csak a beállításokban jelzi, ha van új. */
    private fun checkUpdateDaily() {
        if (System.currentTimeMillis() - prefs.getLong("update_checked", 0) < 24 * 60 * 60_000L) return
        Thread {
            Update.latest()?.let {
                prefs.edit().putString("update_latest", it).putLong("update_checked", System.currentTimeMillis()).apply()
            }
        }.start()
    }

    private fun checkUpdateNow() {
        toast("Keresem…")
        Thread {
            val v = Update.latest()
            if (v != null) prefs.edit().putString("update_latest", v).putLong("update_checked", System.currentTimeMillis()).apply()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                val new = knownUpdate()
                when {
                    v == null -> toast("Most nem érem el a kiadásokat, próbáld később")
                    new == null -> toast("A legfrissebb fut: ${versionName()}")
                    else -> AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Új verzió: $new")
                        .setMessage("Most a ${versionName()} fut. A letöltés után nyisd meg a fájlt, és válaszd a Frissítést. A beállításaid megmaradnak.")
                        .setPositiveButton("Letöltés") { _, _ ->
                            safeStart(Intent(Intent.ACTION_VIEW, Uri.parse(Update.APK_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                        .setNegativeButton("Később", null)
                        .show()
                }
            }
        }.start()
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        if (requestCode == REQ_SAVE || requestCode == REQ_LOAD) {
            val uri = data?.data
            if (!crashMode && resultCode == RESULT_OK && uri != null) { if (requestCode == REQ_SAVE) saveBackup(uri) else loadBackup(uri) }
            return
        }
        if (::panelWidget.isInitialized && panelWidget.onResult(requestCode, resultCode, data)) return
        super.onActivityResult(requestCode, resultCode, data)
    }

    override fun onStart() {
        super.onStart()
        if (::panelWidget.isInitialized) safe("panelWidget") { panelWidget.start() }
    }

    override fun onStop() {
        stoppedOnce = true
        if (::panelWidget.isInitialized) panelWidget.stop()
        super.onStop()
    }

    private fun openPanel() {
        val w = if (shown("workout")) View.VISIBLE else View.GONE
        workout.card.visibility = w
        workoutDivider.visibility = w
        workout.refresh()
        val iv = if (shown("iris")) View.VISIBLE else View.GONE
        irisCard.view.visibility = iv
        irisDivider.visibility = iv
        irisCard.collapse()
        safe("irisCard") { irisCard.refresh() }
        renderMarket()
        renderBook()
        Market.refresh(this, force = false) { runOnUiThread { renderMarket() } }
        panel.alpha = 0f
        panel.translationX = -dp(32).toFloat()
        panel.visibility = View.VISIBLE
        panel.animate().alpha(1f).translationX(0f).setDuration(180).withLayer().start()
    }

    private fun hidePanel() {
        if (panel.visibility != View.VISIBLE) return
        panel.animate().alpha(0f).translationX(-dp(24).toFloat()).setDuration(150).withLayer()
            .withEndAction { panel.visibility = View.GONE; panel.translationX = 0f }.start()
    }

    private fun renderMarket() {
        marketBox.removeAllViews()
        val (quotes, time) = Market.cached(this)
        if (quotes.isEmpty()) {
            marketBox.addView(label("Még nincs adat. Koppints lent a frissítésre.", 18f, fItal, MUTED), lp(MATCH_PARENT))
        }
        for (q in quotes) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(46)
            }
            row.addView(label(q.label, 23f, fMed, INK), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            row.addView(label(Market.fmt(q), 23f, fMed, INK), lp())
            val ch = Market.fmtChange(q)
            val up = (q.changePct ?: 0.0) >= 0
            row.addView(label(ch ?: "", 16f, fItal, if (up) GOLD else ROSE).apply {
                gravity = Gravity.END
            }, LinearLayout.LayoutParams(dp(64), WRAP_CONTENT))
            marketBox.addView(row, lp(MATCH_PARENT))
        }
        marketStamp.text = if (time > 0)
            "frissítve: " + SimpleDateFormat("MMMM d. H:mm", Locale("hu")).format(Date(time)) + " · koppints a frissítéshez"
        else "koppints a frissítéshez"
    }

    private fun editTickers() {
        val list = Market.tickers(this)
        val items = (list.map { "${it.label}  (${it.symbol})" } + "+ Új érték").toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Piac – értékek")
            .setItems(items) { _, which ->
                if (which < list.size) {
                    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle(list[which].label)
                        .setPositiveButton("Törlés") { _, _ ->
                            Market.saveTickers(this, list.filterIndexed { i, _ -> i != which })
                            renderMarket()
                        }
                        .setNegativeButton("Mégse", null)
                        .show()
                } else addTicker(list)
            }
            .show()
    }

    private fun addTicker(list: List<Ticker>) {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(8), dp(24), 0) }
        val name = EditText(this).apply { hint = "Név (pl. OTP)" }
        val sym = EditText(this).apply { hint = "Yahoo jel (pl. OTP.BD, GC=F)" }
        box.addView(name); box.addView(sym)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Új érték")
            .setView(box)
            .setPositiveButton("Hozzáadás") { _, _ ->
                val n = name.text.toString().trim().replace("|", "").replace(";", "")
                val sy = sym.text.toString().trim().replace("|", "").replace(";", "")
                if (n.isNotEmpty() && sy.isNotEmpty()) {
                    Market.saveTickers(this, list + Ticker(n, sy))
                    marketStamp.text = "frissítés…"
                    Market.refresh(this, force = true) { runOnUiThread { renderMarket() } }
                }
            }
            .setNegativeButton("Mégse", null)
            .show()
    }

    private fun renderBook() {
        val n = BookNotes.pick(this, bookOffset)
        bookShown = n
        if (n == null) {
            bookText.text = "Minden gondolatot elrejtettél. Írj be újat, vagy hozd vissza őket az Összes alatt."
            bookText.setTextColor(MUTED)
            bookSource.text = ""
        } else {
            bookText.text = if (n.userIndex >= 0) "„${n.text}”" else n.text
            bookText.setTextColor(INK)
            bookSource.text = if (n.source.isNotBlank()) "— ${n.source}" else ""
        }
        bookAll.text = "Összes"
    }

    private fun removeBookNote(n: BookNote) {
        val own = n.userIndex >= 0
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (own) "Törlöd ezt a gondolatot?" else "Elrejted ezt a gondolatot?")
            .setMessage(if (own) n.text else "Többé nem jelenik meg. Az Összes alatt bármikor visszahozhatod.")
            .setPositiveButton(if (own) "Törlés" else "Elrejtés") { _, _ -> BookNotes.remove(this, n); renderBook() }
            .setNegativeButton("Mégse", null)
            .show()
    }

    private fun addBookNote() {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(8), dp(24), 0) }
        val text = EditText(this).apply { hint = "Gondolat"; minLines = 3; gravity = Gravity.TOP or Gravity.START }
        val src = EditText(this).apply { hint = "Forrás"; setText(BookNotes.lastSource(this@MainActivity)) }
        val choose = TextView(this).apply {
            this.text = "Könyv választása a listából…"
            textSize = 16f
            setPadding(0, dp(14), 0, dp(10))
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setItems(BookNotes.SOURCES.toTypedArray()) { _, w -> src.setText(BookNotes.SOURCES[w]) }
                    .show()
            }
        }
        box.addView(text); box.addView(src); box.addView(choose)
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Új gondolat")
            .setView(box)
            .setPositiveButton("Mentés") { _, _ ->
                val t = text.text.toString().trim()
                if (t.isNotEmpty()) {
                    BookNotes.add(this, BookNote(t, src.text.toString().trim()))
                    bookOffset = 0
                    renderBook()
                }
            }
            .setNegativeButton("Mégse", null)
            .show()
    }

    private fun listBookNotes() {
        val all = BookNotes.pool(this)
        val hiddenN = BookNotes.hiddenCount(this)
        val items = all.map { n ->
            (if (n.userIndex >= 0) "★ " else "") + n.text.take(80) + (if (n.text.length > 80) "…" else "") +
                (if (n.source.isNotBlank()) "\n— ${n.source.substringBefore(" · ")}" else "")
        }.toMutableList()
        if (hiddenN > 0) items.add("↺ Elrejtett gondolatok visszahozása ($hiddenN)")
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Gondolatok (${all.size})")
            .setItems(items.toTypedArray()) { _, which ->
                if (which >= all.size) { BookNotes.restoreHidden(this); renderBook(); return@setItems }
                val n = all[which]
                AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                    .setMessage(n.text + (if (n.source.isNotBlank()) "\n\n— ${n.source}" else ""))
                    .setPositiveButton("Rendben", null)
                    .setNegativeButton(if (n.userIndex >= 0) "Törlés" else "Elrejtés") { _, _ ->
                        BookNotes.remove(this, n); renderBook()
                    }
                    .show()
            }
            .setPositiveButton("Bezárás", null)
            .show()
    }

    // ---------- zene ----------

    private fun mediaKey(code: Int) {
        val am = getSystemService(AudioManager::class.java)
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, code))
        handler.postDelayed({ refreshMedia() }, 450)
        handler.postDelayed({ refreshMedia() }, 1500)
    }

    private fun refreshMedia() {
        val playing = getSystemService(AudioManager::class.java).isMusicActive
        playBtn.set(if (playing) 2 else 1)
    }

    private fun openSpotify() {
        apps.firstOrNull { it.pkg == "com.spotify.music" }?.let { launch(it, bypassPause = true) }
    }

    // ---------- gyorsjegyzet ----------

    private fun buildNote() {
        note = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ColorDrawable(OVERLAY)
            visibility = View.GONE
            isClickable = true
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(label("JEGYZET", 13f, fSemi, GOLD).apply { letterSpacing = 0.23f }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        head.addView(label("Mégse", 18f, fMed, MUTED).apply {
            minHeight = dp(44)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), 0, 0, 0)
            setOnClickListener { hideNote() }
        }, lp())
        note.addView(head, lp(MATCH_PARENT))
        noteInput = EditText(this).apply {
            background = null
            setPadding(0, dp(8), 0, dp(10))
            textSize = 24f
            typeface = fItal
            setTextColor(INK)
            setHintTextColor(HINT)
            hint = "Mit ne felejts el?"
            gravity = Gravity.TOP or Gravity.START
            minLines = 2
            maxLines = 5
            isVerticalScrollBarEnabled = true
        }
        noteEventText = label("", 18f, fMed, MUTED).apply {
            isSingleLine = true; ellipsize = TextUtils.TruncateAt.END; visibility = View.GONE
        }
        note.addView(noteEventText, lp(MATCH_PARENT).apply { topMargin = dp(4) })
        note.addView(noteInput, lp(MATCH_PARENT))
        noteInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) = renderNoteType()
        })
        note.addView(View(this).apply { setBackgroundColor(LINE) },
            LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { bottomMargin = dp(4) })
        val types = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        IrisDraft.Type.values().forEachIndexed { i, t ->
            if (i > 0) types.addView(label("·", 18f, fMed, MUTED2), lp().apply { marginStart = dp(10); marginEnd = dp(10) })
            val v = label(t.label, 18f, fMed, MUTED).apply {
                minHeight = dp(48)
                gravity = Gravity.CENTER_VERTICAL
                setOnClickListener { noteType = t; noteDay = null; noteNoDay = false; renderNoteType() }
            }
            noteTypes[t] = v
            types.addView(v, lp())
        }
        note.addView(types, lp(MATCH_PARENT))
        noteParsed = label("", 18f, fItal, INK).apply {
            minHeight = dp(44)
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { pickNoteDay() }
        }
        note.addView(noteParsed, lp(MATCH_PARENT).apply { bottomMargin = dp(4) })
        // a mentés közvetlenül a szöveg alatt van, hogy a billentyűzet ne takarja
        val save = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        save.addView(outlineButton("Mentés az IRIS-be").apply { setOnClickListener { saveToIris() } }, lp())
        save.addView(label("Keep", 18f, fMed, MUTED2).apply {
            minHeight = dp(48)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(20), 0, dp(12), 0)
            contentDescription = "Mentés a Keepbe"
            setOnClickListener { saveNote() }
        }, lp())
        note.addView(save, lp(MATCH_PARENT).apply { topMargin = dp(6) })
        irisStatus = label("", 16f, fItal, ROSE).apply { visibility = View.GONE; setOnClickListener { irisHelp() }; setLineSpacing(0f, 1.1f) }
        note.addView(irisStatus, lp(MATCH_PARENT).apply { topMargin = dp(10) })

        note.addView(label("LEGUTÓBBI", 13f, fSemi, MUTED2).apply { letterSpacing = 0.23f; noteRecent += this },
            lp().apply { topMargin = dp(28); bottomMargin = dp(6) })
        noteList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        note.addView(ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(noteList, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            noteRecent += this
        }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }

    private fun localNotes(): MutableList<String> {
        val arr = try { JSONArray(prefs.getString("quick_notes", null) ?: "[]") } catch (_: Exception) { JSONArray() }
        return (0 until arr.length()).map { arr.getString(it) }.toMutableList()
    }

    private fun storeNotes(list: List<String>) {
        val arr = JSONArray()
        list.take(30).forEach { arr.put(it) }
        prefs.edit().putString("quick_notes", arr.toString()).apply()
    }

    private fun renderNotes() {
        noteList.removeAllViews()
        val list = localNotes()
        if (list.isEmpty()) {
            noteList.addView(label("Még nincs mentett jegyzet.", 17f, fItal, MUTED2), lp())
            return
        }
        list.forEachIndexed { i, t ->
            noteList.addView(label(t, 18f, fMed, MUTED).apply {
                maxLines = 3
                ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(10), 0, dp(10))
                setOnClickListener {
                    AlertDialog.Builder(this@MainActivity, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setMessage(t)
                        .setPositiveButton("Küldés a Keepbe") { _, _ -> sendToKeep(t) }
                        .setNeutralButton("Törlés") { _, _ ->
                            val l = localNotes(); if (i in l.indices) l.removeAt(i); storeNotes(l); renderNotes()
                        }
                        .setNegativeButton("Bezárás", null)
                        .show()
                }
            }, lp(MATCH_PARENT))
        }
    }

    // ---------- küldés az IRIS-be ----------

    private val noteTypes = HashMap<IrisDraft.Type, TextView>()
    private val noteRecent = ArrayList<View>()
    private lateinit var noteParsed: TextView
    private lateinit var noteEventText: TextView
    private lateinit var irisStatus: TextView
    private var noteType = IrisDraft.Type.NOTE
    private var noteDay: java.time.LocalDate? = null
    private var noteNoDay = false
    private var noteEvent: NextEvent? = null
    private var irisResult = Iris.Result.SENT

    /** Félbehagyott szövegek: a találkozóhoz kezdett jegyzet nem keveredik a sima jegyzettel. */
    private val noteDrafts = HashMap<String, String>()
    private fun noteKey() = noteEvent?.let { "${it.id}:${it.end}" } ?: ""

    private fun draft() = IrisDraft.of(noteType, noteInput.text.toString(), noteDay, noteNoDay)

    private fun renderNoteType() {
        if (!::noteParsed.isInitialized) return
        noteTypes.forEach { (t, v) -> v.setTextColor(if (t == noteType) GOLD else MUTED); v.isSelected = t == noteType }
        noteInput.hint = when (noteType) {
            IrisDraft.Type.NOTE -> if (noteEvent != null) "Hogy ment?" else "Mit ne felejts el?"
            IrisDraft.Type.CALL -> "Név, téma, nap és óra"
            IrisDraft.Type.TODO -> "Mit, és mikorra?"
        }
        noteParsed.visibility = if (noteType == IrisDraft.Type.NOTE) View.GONE else View.VISIBLE
        if (noteType != IrisDraft.Type.NOTE) noteParsed.text = draft().summary(java.time.LocalDate.now())
    }

    private fun pickNoteDay() {
        val d = draft().due ?: java.time.LocalDate.now()
        android.app.DatePickerDialog(this, android.R.style.Theme_DeviceDefault_Dialog_Alert,
            { _, y, m, day -> noteDay = java.time.LocalDate.of(y, m + 1, day); noteNoDay = false; renderNoteType() },
            d.year, d.monthValue - 1, d.dayOfMonth).apply {
            datePicker.minDate = System.currentTimeMillis() - 1000
            datePicker.firstDayOfWeek = Calendar.MONDAY
            if (noteType == IrisDraft.Type.TODO) setButton(android.app.Dialog.BUTTON_NEUTRAL, "Nincs határidő") { _, _ ->
                noteDay = null; noteNoDay = true; renderNoteType()
            }
        }.show()
    }

    private fun saveToIris() {
        val raw = noteInput.text.toString().trim()
        if (raw.isEmpty()) { hideNote(); return }
        val d = draft()
        if (d.empty) { toast(if (noteType == IrisDraft.Type.CALL) "Írd be, kit hívj vissza" else "Írd be, mi a teendő"); return }
        val e = noteEvent
        val id = Iris.newId()
        val now = System.currentTimeMillis()
        // előbb a telefonra, csak utána a naptárba
        val json = d.json(id, now, e?.rawTitle, e?.let { Iris.day(it.begin) })
        Iris.enqueue(this, id, json, now)
        // a kártyán addig is látszódjon, amíg az IRIS nem vette át
        if (d.type == IrisDraft.Type.CALL) IrisLocal(prefs).add(id, json)
        storeNotes(listOf(e?.let { "${it.title}: $raw" } ?: raw) + localNotes())
        if (d.tooLong) toast("Hosszú volt, az IRIS a rövidített szöveget kapja. A teljes itt megmarad.")
        noteSaved()
        if (Iris.canWrite(this)) flushIris(tell = true)
        else requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR), 5)
    }

    /** Sikeres mentés: a piszkozat törölhető, és a „Hogy ment?” sor is csak most tűnik el. */
    private fun noteSaved() {
        noteEvent?.let { markAfterDone(it); refreshAfter() }
        noteDrafts.remove(noteKey())
        noteInput.setText("")
        hideNote()
    }

    private fun flushIris(tell: Boolean) {
        Iris.flush(this) { r ->
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                irisResult = r
                // a kért szinkron után magától újra megnézi
                if (r == Iris.Result.NO_CALENDAR && irisRetry < 6) { irisRetry++; handler.postDelayed({ if (!isDestroyed) flushIris(tell = false) }, 20_000) }
                else if (r == Iris.Result.SENT) irisRetry = 0
                if (panel.visibility == View.VISIBLE) irisCard.refresh()
                renderIrisStatus()
                if (!tell) return@runOnUiThread
                toast(if (r == Iris.Result.SENT) "Mentve az IRIS-be" else "Megőriztem, később küldöm")
                // a tennivalót egyszer külön is kiírja, utána a jegyzet képernyőn marad ott
                if (r.problem != null && r != Iris.Result.ERROR && prefs.getString("iris_warned", null) != r.name) {
                    AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
                        .setTitle("Megőriztem, később küldöm").setMessage(r.problem)
                        .setPositiveButton("Rendben", null).setNeutralButton("Mit lát a telefon?") { _, _ -> irisHelp() }.show()
                }
                prefs.edit().apply { if (r == Iris.Result.SENT) remove("iris_warned") else putString("iris_warned", r.name) }.apply()
            }
        }
    }

    private fun irisHelp() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("A telefon naptárai").setMessage(Iris.seen(this)).setPositiveButton("Rendben", null)
            .setNeutralButton("Újra") { _, _ -> flushIris(tell = Iris.queue(this).isNotEmpty()) }.show()
    }

    private fun renderIrisStatus() {
        val n = Iris.queue(this).size
        irisStatus.visibility = if (n > 0) View.VISIBLE else View.GONE
        irisStatus.text = "$n elem vár küldésre. ${irisResult.problem ?: ""}".trim()
    }

    private fun openNote(e: NextEvent? = null) {
        noteDrafts[noteKey()] = noteInput.text.toString()
        noteEvent = e
        noteType = IrisDraft.Type.NOTE
        noteDay = null
        noteNoDay = false
        noteInput.setText(noteDrafts[noteKey()] ?: "")
        noteInput.setSelection(noteInput.text.length)
        noteEventText.text = if (e != null) afterText.text else ""
        noteEventText.visibility = if (e != null) View.VISIBLE else View.GONE
        renderNoteType()
        renderIrisStatus()
        note.alpha = 0f
        note.translationX = dp(32).toFloat()
        note.visibility = View.VISIBLE
        note.animate().alpha(1f).translationX(0f).setDuration(180).withLayer().start()
        renderNotes()
        noteInput.requestFocus()
        handler.postDelayed({
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                .showSoftInput(noteInput, InputMethodManager.SHOW_IMPLICIT)
        }, 200)
    }

    private fun hideNote() {
        if (note.visibility != View.VISIBLE) return
        hideKeyboard()
        noteInput.clearFocus()
        note.visibility = View.GONE
    }

    private fun saveNote() {
        val typed = noteInput.text.toString().trim()
        if (typed.isEmpty()) { hideNote(); return }
        val text = noteEvent?.let { "${it.title}: $typed" } ?: typed
        // 1) helyben is megmarad, így semmi nem vész el
        storeNotes(listOf(text) + localNotes())
        // 2) vágólapra is
        try {
            getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Jegyzet", text))
        } catch (_: Exception) {}
        noteSaved()
        // 3) ha van benne nap/időpont: naptárba is?
        val at = NoteTime.parse(typed)
        if (at == null) { sendToKeep(text); return }
        val whenText = SimpleDateFormat("EEEE H:mm", Locale("hu")).format(Date(at))
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Naptárba is?")
            .setMessage("$whenText\n\n$text")
            .setPositiveButton("Naptárba is") { _, _ -> sendToKeep(text, calendarAt = at) }
            .setNegativeButton("Csak Keep") { _, _ -> sendToKeep(text) }
            .show()
    }

    private fun sendToKeep(text: String, calendarAt: Long? = null) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, text)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val keepIntent = Intent(send).setPackage("com.google.android.keep")
        val cal = calendarAt?.let { at ->
            Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI)
                .putExtra(CalendarContract.Events.TITLE, text.lineSequence().first().take(80))
                .putExtra(CalendarContract.Events.DESCRIPTION, text)
                .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, at)
                .putExtra(CalendarContract.EXTRA_EVENT_END_TIME, at + 30 * 60_000L)
                .apply { if (apps.any { it.pkg == "com.google.android.calendar" }) setPackage("com.google.android.calendar") }
        }
        // a naptár kerül felülre, utána a Keep jön elő
        val ok = try {
            if (cal != null) startActivities(arrayOf(keepIntent, cal)) else startActivity(keepIntent)
            true
        } catch (_: Exception) {
            if (cal != null) safeStart(cal.setPackage(null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            false
        }
        if (!ok) {
            try { startActivity(Intent.createChooser(send, "Jegyzet mentése").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            catch (_: Exception) {}
        }
        Toast.makeText(this, "Elmentve a Fókuszba is (balra húzva megtalálod)", Toast.LENGTH_SHORT).show()
    }

    private fun refreshTime() {
        clock.invalidate()
        val date = SimpleDateFormat("EEEE · MMMM d.", Locale("hu")).format(Date())
        dateText.text = (if (shown("weather")) Weather.cached(this) else null)?.let { "$date · $it" } ?: date
        safe("refreshEvent") { refreshEvent() }
        safe("refreshFocus") { refreshFocus() }
        safe("refreshSaying") { refreshSaying() }
        safe("refreshSeason") { refreshSeason() }
        safe("refreshChain") { refreshChain() }
        safe("refreshBattery") { refreshBattery() }
        safe("refreshMedia") { refreshMedia() }
        safe("applyVisibility") { applyVisibility() }
        safe("refreshDim") { refreshDim() }
        safe("refreshTint") { refreshTint() }
        safe("refreshSun") { refreshSun() }
        safe("refreshAfter") { refreshAfter() }
        safe("theme") { if (prefs.getString("theme", "dark") == "auto" && homeIdle()) switchThemeIfNeeded() }
        safe("updateCsend") { updateCsend() }
        safe("updateCar") { updateCar() }
        safe("irisCard") { if (panel.visibility == View.VISIBLE && shown("iris")) irisCard.refresh() }
    }

    // ---------- mi látszódjon ----------

    private val toggles = listOf(
        "season" to "Mikroévszak",
        "media" to "Zenevezérlő",
        "chain" to "Fókusz-lánc (pöttyök)",
        "weather" to "Időjárás",
        "event" to "Következő esemény",
        "saying" to "Japán gondolat",
        "dim" to "Esti halványítás",
        "glow" to "Arany varrat felizzása",
        "shimmer" to "Arany csillogás a varraton",
        "particles" to "Évszakos részecskék",
        "ink" to "Tus-megjelenés",
        "tint" to "Napszak-fény",
        "enso" to "Ensō a fókuszblokk végén",
        "ripple" to "Tintacsepp érintésre",
        "sun" to "A nap íve",
        "charge" to "Töltés: arany varrat",
        "after" to "„Hogy ment?” esemény után",
        "iris" to "IRIS a panelen",
        "workout" to "Reggeli edzés a panelen",
    )

    private fun shown(key: String) = prefs.getBoolean("show_$key", true)

    private fun applyVisibility() {
        seasonText.visibility = if (shown("season") && !squeezeSeason) View.VISIBLE else View.INVISIBLE
        mediaRow.visibility = if (shown("media")) View.VISIBLE else View.GONE
        dots.visibility = if (shown("chain")) View.VISIBLE else View.GONE
        sayingBox.visibility = if (shown("saying") && !squeezeSaying) View.VISIBLE else View.GONE
    }

    private var rowsKey = ""

    /** Ha egy sor megjelent vagy eltűnt, a helyszűke miatt elrejtett sorok újra esélyt kapnak. */
    private fun rowsChanged() {
        val k = "${eventText.visibility}|${afterText.visibility}|${batteryText.visibility}|${carChip.visibility}|${workoutChip.visibility}"
        if (k == rowsKey) return
        rowsKey = k
        squeezeSaying = false
        squeezeSeason = false
        applyVisibility()
    }

    private fun pickVisible() {
        val labels = toggles.map { it.second }.toTypedArray()
        val checked = toggles.map { shown(it.first) }.toBooleanArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Mi látszódjon?")
            .setMultiChoiceItems(labels, checked) { _, w, on ->
                prefs.edit().putBoolean("show_${toggles[w].first}", on).apply()
            }
            .setPositiveButton("Kész") { _, _ -> refreshTime() }
            .setOnDismissListener { refreshTime() }
            .show()
    }

    // ---------- esti halványítás ----------

    /** A Csend mód előtti órában a kezdőképernyő fokozatosan sötétedik. */
    private fun refreshDim() {
        val on = prefs.getBoolean("csend_on", true) && shown("dim")
        val start = prefs.getInt("csend_start", 22 * 60)
        val c = Calendar.getInstance()
        val now = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        val before = (start - now + 24 * 60) % (24 * 60) // perc a Csendig
        dimLayer.alpha = if (on && before in 1..60) (60 - before) / 60f * 0.45f else 0f
    }

    // ---------- mikroévszak ----------

    private fun refreshSeason() {
        val (cur, _) = Season.now()
        seasonText.text = "${cur.jp} · ${cur.hu}"
    }

    private fun showSeason() {
        val (cur, next) = Season.now()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("${cur.jp}  ·  ${cur.reading}")
            .setMessage("${cur.hu}\n\n" + (Season.HAIKU[cur.jp]?.let { "$it\n\n" } ?: "") +
                "A japán naptár 24 évszakának egyike, nagyjából két hétig tart.\n\n" +
                "Következik (${next.month}. ${next.day}.): ${next.jp} · ${next.hu}")
            .setPositiveButton("Rendben", null)
            .show()
    }

    // ---------- fókusz-lánc ----------

    private fun refreshChain() {
        val (week, todayIdx) = Chain.week(this)
        dots.done = week
        dots.todayIndex = todayIdx
    }

    private fun showChain() {
        val (week, _) = Chain.week(this)
        val n = week.count { it }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Fókusz-lánc")
            .setMessage(
                "A héten $n napon fejeztél be legalább egy fókuszblokkot.\n\n" +
                    "Arany pötty: kész nap. Új blokkot a FÓKUSZ · BE feliratra koppintva indíthatsz."
            )
            .setPositiveButton("Rendben", null)
            .show()
    }

    // ---------- akku ----------

    private var lastCharge = -2

    private fun refreshBattery() {
        val b = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val plugged = (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else 100
        if (pct <= 20 && !plugged) {
            batteryText.text = "akku $pct%"
            batteryText.visibility = View.VISIBLE
        } else batteryText.visibility = View.GONE
        rowsChanged()
        val chargeKey = if (plugged && shown("charge")) pct else -1
        if (chargeKey != lastCharge) {
            lastCharge = chargeKey
            glow.setCharging(if (chargeKey >= 0) chargeKey else null)
        }
    }

    // ---------- autós mód ----------

    private fun buildCar() {
        car = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(OVERLAY)
            visibility = View.GONE
            isClickable = true
        }
        carTitle = label("AUTÓ", 13f, fSemi, GOLD).apply { letterSpacing = 0.23f }
        car.addView(carTitle, lp())
        car.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        car.addView(label("Waze", 64f, fMed, INK).apply {
            minHeight = dp(110)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { launchSlotOrPkg(4, "com.waze") }
        }, lp(MATCH_PARENT))
        car.addView(View(this).apply { setBackgroundColor(DIVIDER) },
            LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { topMargin = dp(8); bottomMargin = dp(8) })
        car.addView(label("Telefon", 64f, fMed, INK).apply {
            minHeight = dp(110)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { launchSlot(0) }
        }, lp(MATCH_PARENT))
        car.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        car.addView(label("Nem vezetek", 18f, fMed, MUTED).apply {
            minHeight = dp(48)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener {
                Car.deactivate(this@MainActivity)
                updateCar()
            }
        }, lp())
        car.addView(label("Autós mód beállítása", 15f, fMed, MUTED2).apply {
            minHeight = dp(48)
            gravity = Gravity.CENTER_VERTICAL
            setOnClickListener { pickCar() }
        }, lp())
    }

    private val carLink by lazy { CarLink(this) { runOnUiThread { if (!isDestroyed && !crashMode) updateCar() } } }
    private lateinit var carTitle: TextView

    private fun launchSlotOrPkg(slot: Int, pkg: String) {
        val entry = apps.firstOrNull { it.pkg == pkg }
        if (entry != null) launch(entry, bypassPause = true) else launchSlot(slot)
    }

    private fun carMenu() {
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(prefs.getString("car_name", "") ?: "")
            .setItems(arrayOf("Elrejtés a következő útig", "Másik eszköz vagy kikapcsolás")) { _, i ->
                if (i == 0) { Car.dismiss(this); updateCar() } else pickCar()
            }
            .setNegativeButton("Mégse", null)
            .show()
    }

    private fun updateCar() {
        val addr = Car.address(this)
        if (addr != null) carLink.open()
        val here = addr != null && carLink.connected(addr)
        val on = here && Car.active(this, System.currentTimeMillis())
        carChip.text = "Autós mód ›  ${prefs.getString("car_name", "")}"
        carChip.visibility = if (here && !on && !Car.dismissed(this)) View.VISIBLE else View.GONE
        rowsChanged()
        if (on) carTitle.text = "AUTÓ · ${prefs.getString("car_name", "")?.uppercase()}"
        if (on && car.visibility != View.VISIBLE) {
            closeDrawer(); hidePause(); hideNote(); hidePanel(); hideGreet(); stopBreath(startFocus = false); hideKeyboard()
        }
        car.visibility = if (on) View.VISIBLE else View.GONE
    }

    private fun pickCar() {
        if (checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.BLUETOOTH_CONNECT), 3)
            return
        }
        val bonded = try {
            getSystemService(BluetoothManager::class.java)?.adapter?.bondedDevices?.toList().orEmpty()
        } catch (_: SecurityException) { emptyList() }
        val names = bonded.map { d -> try { d.name ?: d.address } catch (_: SecurityException) { d.address } }
        val items = (names + "Autós mód kikapcsolása").toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(if (bonded.isEmpty()) "Nincs párosított eszköz" else "Melyik az autód?")
            .setItems(items) { _, which ->
                if (which < bonded.size) {
                    prefs.edit().putString("car_addr", bonded[which].address)
                        .putString("car_name", names[which]).remove("car_dismissed").remove("car_active_at").remove("car_lost_at").apply()
                } else {
                    prefs.edit().remove("car_addr").remove("car_name").putBoolean("car_connected", false).apply()
                }
                updateCar()
            }
            .show()
    }

    private fun refreshSlots() {
        SLOTS.forEachIndexed { i, slot ->
            val pkg = slotPackage(i)
            val v = slotViews[i]
            v.text = prefs.getString("slot_${i}_label", null) ?: slot.name
            v.alpha = if (pkg != null || i == 0) 1f else 0.4f
        }
    }

    private fun slotPackage(i: Int): String? {
        prefs.getString("slot_$i", null)?.let { saved ->
            if (apps.any { it.pkg == saved }) return saved
        }
        val slot = SLOTS[i]
        slot.packages.firstOrNull { p -> apps.any { it.pkg == p } }?.let { return it }
        slot.labelMatch?.let { m -> apps.firstOrNull { it.label.lowercase().contains(m) }?.let { return it.pkg } }
        return null
    }

    private fun launchSlot(i: Int) {
        val pkg = slotPackage(i)
        if (pkg == null) {
            if (i == 0) { safeStart(Intent(Intent.ACTION_DIAL)); return }
            pickForSlot(i); return
        }
        val entry = apps.firstOrNull { it.pkg == pkg }
        if (entry != null) launch(entry) else pickForSlot(i)
    }

    private fun pickForSlot(i: Int) {
        if (apps.isEmpty()) loadApps()
        val labels = (listOf("↺ Alapértelmezett (${SLOTS[i].name})") + apps.map { it.label }).toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Mi kerüljön ide?")
            .setItems(labels) { _, which ->
                if (which == 0) {
                    prefs.edit().remove("slot_$i").remove("slot_${i}_label").apply()
                } else {
                    val a = apps[which - 1]
                    prefs.edit().putString("slot_$i", a.pkg).putString("slot_${i}_label", a.label).apply()
                }
                refreshSlots()
            }
            .show()
    }

    private fun openClockApp() {
        listOf("com.sec.android.app.clockpackage", "com.google.android.deskclock")
            .firstNotNullOfOrNull { p -> apps.firstOrNull { it.pkg == p } }
            ?.let { launch(it) }
    }

    // ---------- összes app ----------

    private fun buildDrawer() {
        drawer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = ColorDrawable(OVERLAY)
            visibility = View.GONE
            isClickable = true
        }
        drawer.addView(label("KERESÉS", 13f, fSemi, GOLD).apply { letterSpacing = 0.23f }, lp())

        search = EditText(this).apply {
            background = null
            setPadding(0, dp(8), 0, dp(10))
            textSize = 26f
            typeface = fItal
            setTextColor(INK)
            setHintTextColor(HINT)
            hint = "Írd be, mit keresel…"
            isSingleLine = true
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, _, _ ->
                visibleApps().firstOrNull()?.let { launch(it) }
                true
            }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: Editable?) = renderDrawer()
            })
        }
        drawer.addView(search, lp(MATCH_PARENT).apply { topMargin = dp(4) })
        drawer.addView(View(this).apply { setBackgroundColor(LINE) },
            LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { bottomMargin = dp(16) })

        drawerList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        drawerScroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            addView(drawerList, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        drawer.addView(drawerScroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
    }

    private fun query() = fold(search.text.toString().trim())

    private fun visibleApps(): List<AppEntry> {
        val q = query()
        val r = restricted()
        return apps.filter { it.pkg !in r && (q.isEmpty() || fold(it.label).contains(q)) }
    }

    private fun renderDrawer() {
        val key = "${query()}|${apps.hashCode()}|${restricted().hashCode()}"
        if (key == drawerKey && drawerList.childCount > 0) return
        drawerKey = key
        drawerList.removeAllViews()
        val q = query()
        var last = ""
        for (a in visibleApps()) {
            val letter = a.label.take(1).uppercase()
            val first = letter != last
            last = letter
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = dp(46)
                isClickable = true
                setOnClickListener { launch(a) }
                setOnLongClickListener { appMenu(a); true }
            }
            row.addView(label(if (first) letter else "", 15f, fSemi, GOLD), LinearLayout.LayoutParams(dp(28), WRAP_CONTENT))
            row.addView(label(a.label, 23f, fMed, INK), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            drawerList.addView(row, lp(MATCH_PARENT))
        }

        val r = restricted()
        val limited = apps.filter { it.pkg in r && (q.isEmpty() || fold(it.label).contains(q)) }
        if (limited.isNotEmpty()) {
            drawerList.addView(View(this).apply { setBackgroundColor(DIVIDER) },
                LinearLayout.LayoutParams(MATCH_PARENT, dp(1)).apply { topMargin = dp(28); bottomMargin = dp(18) })
            drawerList.addView(label("KORLÁTOZVA", 13f, fSemi, MUTED2).apply { letterSpacing = 0.23f },
                lp().apply { bottomMargin = dp(4) })
            for (a in limited) {
                val row = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    minimumHeight = dp(44)
                    isClickable = true
                    setOnClickListener { showPause(a) }
                    setOnLongClickListener { appMenu(a); true }
                }
                row.addView(label(a.label, 21f, fMed, MUTED2), LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                row.addView(label("$PAUSE_SECONDS mp szünet", 15f, fItal, MUTED2), lp())
                drawerList.addView(row, lp(MATCH_PARENT))
            }
        }
        drawerList.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, dp(40)))
    }

    private fun openDrawer() {
        drawerOpen = true
        search.setText("")
        renderDrawer()
        drawerScroll.scrollTo(0, 0)
        drawer.alpha = 0f
        drawer.translationY = dp(24).toFloat()
        drawer.visibility = View.VISIBLE
        drawer.animate().alpha(1f).translationY(0f).setDuration(180).withLayer().start()
        home.animate().alpha(0f).setDuration(150).withLayer().start()
    }

    private fun closeDrawer() {
        if (!drawerOpen) { home.alpha = 1f; return }
        drawerOpen = false
        hideKeyboard()
        search.clearFocus()
        drawer.animate().alpha(0f).setDuration(150).withLayer().withEndAction { drawer.visibility = View.GONE }.start()
        home.animate().alpha(1f).setDuration(180).withLayer().start()
    }

    private fun appMenu(a: AppEntry) {
        val isLimited = a.pkg in restricted()
        val items = arrayOf(
            if (isLimited) "Korlátozás feloldása" else "Korlátozás ($PAUSE_SECONDS mp szünet indítás előtt)",
            "Alkalmazás infó",
            "Eltávolítás",
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(a.label)
            .setItems(items) { _, which ->
                when (which) {
                    0 -> {
                        val set = restricted().toMutableSet()
                        if (isLimited) set.remove(a.pkg) else set.add(a.pkg)
                        prefs.edit().putStringSet("restricted", set).apply()
                        renderDrawer()
                    }
                    1 -> safeStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.pkg}")))
                    2 -> safeStart(Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.pkg}")))
                }
            }
            .show()
    }

    private fun restricted(): Set<String> =
        prefs.getStringSet("restricted", null) ?: DEFAULT_RESTRICTED

    // ---------- lassított indítás ----------

    private fun buildPause() {
        pause = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(NIGHT)
            visibility = View.GONE
            isClickable = true
        }
        pause.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        pause.addView(label("Lélegezz.", 34f, fItal, NIGHT_INK), lp())
        pauseName = label("", 20f, fMed, NIGHT_MUTED).apply { gravity = Gravity.CENTER }
        pause.addView(pauseName, lp().apply { topMargin = dp(16) })
        pauseCount = label("", 88f, fMed, GOLD)
        pause.addView(pauseCount, lp().apply { topMargin = dp(40) })
        pause.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))

        pauseOpen = outlineButton("Megnyitás", night = true).apply {
            setOnClickListener {
                if (pauseLeft <= 0) {
                    val t = pauseTarget
                    hidePause()
                    t?.let { launch(it, bypassPause = true) }
                }
            }
        }
        pause.addView(pauseOpen, lp())
        pause.addView(label("Mégse", 18f, fMed, NIGHT_MUTED).apply {
            minHeight = dp(48)
            gravity = Gravity.CENTER
            setPadding(dp(24), 0, dp(24), 0)
            setOnClickListener { hidePause() }
        }, lp().apply { topMargin = dp(8) })
    }

    private val countdown = object : Runnable {
        override fun run() {
            pauseLeft -= 1
            renderPause()
            if (pauseLeft > 0) handler.postDelayed(this, 1000)
        }
    }

    private fun showPause(a: AppEntry) {
        hideKeyboard()
        pauseTarget = a
        pauseLeft = PAUSE_SECONDS
        pauseName.text = "${a.label}\nTényleg erre van most szükséged?"
        renderPause()
        pause.visibility = View.VISIBLE
        handler.removeCallbacks(countdown)
        handler.postDelayed(countdown, 1000)
    }

    private fun renderPause() {
        pauseCount.text = if (pauseLeft > 0) pauseLeft.toString() else "·"
        pauseOpen.alpha = if (pauseLeft > 0) 0.3f else 1f
    }

    private fun hidePause() {
        handler.removeCallbacks(countdown)
        pause.visibility = View.GONE
        pauseTarget = null
    }

    // ---------- csend mód ----------

    private fun buildCsend() {
        csend = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(NIGHT)
            visibility = View.GONE
            isClickable = true
            setOnLongClickListener { showSettings(); true }
        }
        csendTime = label("", 13f, fSemi, NIGHT_MUTED).apply { letterSpacing = 0.23f }
        csend.addView(csendTime, lp())
        val moonBox = FrameLayout(this)
        moonBox.addView(MoonView(this), FrameLayout.LayoutParams(dp(230), dp(230), Gravity.CENTER))
        moonBox.addView(label("静", 160f, Typeface.create(Typeface.SERIF, Typeface.NORMAL), NIGHT_INK),
            FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER))
        csend.addView(moonBox, LinearLayout.LayoutParams(dp(240), dp(240)).apply { topMargin = dp(40) })
        csend.addView(label("Csend", 34f, fItal, NIGHT_INK), lp().apply { topMargin = dp(24) })
        csend.addView(View(this).apply { setBackgroundColor(Color.parseColor("#4A4A4A")) },
            LinearLayout.LayoutParams(dp(32), dp(1)).apply { topMargin = dp(28); bottomMargin = dp(28) })
        csend.addView(label("Most pihenj.\nHolnap folytatod.", 20f, fMed, NIGHT_MUTED).apply {
            gravity = Gravity.CENTER
            setLineSpacing(0f, 1.25f)
        }, lp())
        csend.addView(View(this), LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        csend.addView(label("Telefon", 20f, fMed, NIGHT_INK).apply {
            minHeight = dp(48)
            gravity = Gravity.CENTER
            setPadding(dp(24), 0, dp(24), 0)
            setOnClickListener { launchSlot(0) }
        }, lp().apply { bottomMargin = dp(12) })
        csend.addView(outlineButton("Feloldás 10 percre", night = true).apply {
            setOnClickListener {
                prefs.edit().putLong("unlock_until", System.currentTimeMillis() + 10 * 60 * 1000).apply()
                updateCsend()
                handler.postDelayed({ updateCsend() }, 10 * 60 * 1000L + 500)
            }
        }, lp())
    }

    private fun updateCsend() {
        val on = prefs.getBoolean("csend_on", true)
        val start = prefs.getInt("csend_start", 22 * 60)
        val end = prefs.getInt("csend_end", 6 * 60 + 30)
        val cal = Calendar.getInstance()
        val now = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val inWindow = if (start <= end) now in start until end else (now >= start || now < end)
        val unlocked = System.currentTimeMillis() < prefs.getLong("unlock_until", 0)
        val show = on && inWindow && !unlocked
        csendTime.text = "${hm(start)} – ${hm(end)}"
        if (show && csend.visibility != View.VISIBLE) {
            closeDrawer()
            hidePause()
            hideNote()
            hidePanel()
            hideKeyboard()
        }
        csend.visibility = if (show) View.VISIBLE else View.GONE
    }

    // ---------- beállítások ----------

    private fun showSettings() {
        val on = prefs.getBoolean("csend_on", true)
        val start = prefs.getInt("csend_start", 22 * 60)
        val end = prefs.getInt("csend_end", 6 * 60 + 30)
        val items = arrayOf(
            "Csend mód: ${if (on) "be" else "ki"}",
            "Csend kezdete: ${hm(start)}",
            "Csend vége: ${hm(end)}",
            "Naptár: ${if (prefs.getBoolean("cal_discreet", false)) "diszkrét (csak idő és hely)" else "teljes"}",
            "Naptár hozzáférés",
            "Autós mód: ${prefs.getString("car_name", null) ?: "nincs beállítva"}",
            "Mi látszódjon?",
            "Téma: ${mapOf("dark" to "sötét", "light" to "világos", "auto" to "automatikus")[prefs.getString("theme", "dark")]}",
            "Számlap",
            "Háttérkép beállítása",
            "Kezdőképernyő-app választása",
            "Mentés és visszaállítás",
            knownUpdate()?.let { "Új verzió letölthető: $it" } ?: "Verzió: ${versionName()} · frissítés keresése",
        )
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Fókusz")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> { prefs.edit().putBoolean("csend_on", !on).apply(); updateCsend() }
                    1 -> pickTime(start) { prefs.edit().putInt("csend_start", it).apply(); updateCsend() }
                    2 -> pickTime(end) { prefs.edit().putInt("csend_end", it).apply(); updateCsend() }
                    3 -> {
                        prefs.edit().putBoolean("cal_discreet", !prefs.getBoolean("cal_discreet", false)).apply()
                        refreshEvent()
                    }
                    4 -> if (checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED)
                        safeStart(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                    else requestPermissions(arrayOf(Manifest.permission.READ_CALENDAR), 1)
                    5 -> pickCar()
                    6 -> pickVisible()
                    7 -> pickTheme()
                    8 -> pickFace()
                    9 -> safeStart(Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), "Háttérkép"))
                    10 -> safeStart(Intent(Settings.ACTION_HOME_SETTINGS))
                    11 -> backupMenu()
                    12 -> checkUpdateNow()
                }
            }
            .show()
    }

    private fun pickTime(current: Int, done: (Int) -> Unit) {
        TimePickerDialog(this, android.R.style.Theme_DeviceDefault_Dialog_Alert,
            { _, h, m -> done(h * 60 + m) }, current / 60, current % 60, true).show()
    }

    // ---------- segédek ----------

    /** Az appok listája háttérszálon frissül, hogy a visszatérés ne akadjon. */
    private fun loadAppsAsync() {
        bg.execute {
            val list = try { queryApps() } catch (_: Throwable) { return@execute }
            runOnUiThread {
                if (list != apps) {
                    apps = list
                    refreshSlots()
                    if (drawerOpen) renderDrawer()
                }
            }
        }
    }

    private fun loadApps() { apps = queryApps() }

    private fun queryApps(): List<AppEntry> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val coll = Collator.getInstance(Locale("hu"))
        return packageManager.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .map {
                AppEntry(
                    it.loadLabel(packageManager).toString(),
                    it.activityInfo.packageName,
                    ComponentName(it.activityInfo.packageName, it.activityInfo.name),
                )
            }
            .sortedWith { a, b -> coll.compare(a.label, b.label) }
    }

    private fun launch(a: AppEntry, bypassPause: Boolean = false) {
        if (!bypassPause && a.pkg in restricted()) {
            showPause(a); return
        }
        val i = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(a.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        safeStart(i)
        if (drawerOpen) handler.postDelayed({ closeDrawer() }, 400)
    }

    private fun safeStart(i: Intent) {
        try { startActivity(i) } catch (_: Exception) {}
    }

    private fun expandNotifications() {
        try {
            val sbs = getSystemService("statusbar")
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(sbs)
        } catch (_: Exception) {}
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(root.windowToken, 0)
    }

    private fun outlineButton(text: String, night: Boolean = false) =
        label(text, 18f, fMed, if (night) Color.parseColor("#CFCAC2") else BTN_TEXT).apply {
        minHeight = dp(48)
        gravity = Gravity.CENTER
        letterSpacing = 0.03f
        setPadding(dp(28), 0, dp(28), 0)
        background = GradientDrawable().apply {
            cornerRadius = dp(24).toFloat()
            setStroke(dp(1), if (night) Color.parseColor("#4A4A4A") else BTN_STROKE)
            setColor(Color.TRANSPARENT)
        }
    }

    private fun label(s: String, sizeSp: Float, tf: Typeface, color: Int) = TextView(this).apply {
        text = s
        textSize = sizeSp
        typeface = tf
        setTextColor(color)
        includeFontPadding = false
    }

    private fun hm(m: Int) = String.format("%d:%02d", m / 60, m % 60)

    private fun lp(w: Int = WRAP_CONTENT) = LinearLayout.LayoutParams(w, WRAP_CONTENT)

    private fun dp(v: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
}
