package hu.miki.fokusz

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.PowerManager
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runners.MethodSorters
import java.io.File
import java.time.LocalDate

/** Emulátoros próba a valódi felületen: a gombokat nyomja, és képernyőképet ment. */
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class WorkoutUiTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = ins.targetContext
    private val prefs get() = ctx.getSharedPreferences("fokusz", Context.MODE_PRIVATE)
    private val today = LocalDate.now()
    /** Mindig az élő példány: a rendszer indulás után újraépítheti a képernyőt. */
    private val act: MainActivity get() {
        val m = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
        fun find() = m.getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).filterIsInstance<MainActivity>().first()
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return find()
        var a: MainActivity? = null
        ins.runOnMainSync { a = find() }
        return a!!
    }

    private fun sh(c: String) = ins.uiAutomation.executeShellCommand(c).let { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes().decodeToString() }

    @Before fun clean() {
        listOf("READ_CALENDAR", "POST_NOTIFICATIONS", "BLUETOOTH_CONNECT").forEach { ins.uiAutomation.grantRuntimePermission(ctx.packageName, "android.permission.$it") }
        prefs.edit().clear().putBoolean("csend_on", false).putBoolean("cal_asked", true)
            .putString("greet_morning", "$today").putString("greet_evening", "$today").commit()
    }

    private fun launch(days: Map<LocalDate, String> = emptyMap(), extra: (android.content.SharedPreferences.Editor) -> Unit = {}) {
        prefs.edit().putString("wo_days", WorkoutLog(days.mapKeys { it.key.toString() }).encode()).also(extra).commit()
        ins.startActivitySync(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        Thread.sleep(2000)
        ui { all().firstOrNull { it.isShown && it is TextView && it.text.startsWith("Koppints") }; call("hideGreet") }
        Thread.sleep(300)
    }
    private fun panel() { ui { call("openPanel") }; Thread.sleep(500) }
    private fun call(m: String) { MainActivity::class.java.getDeclaredMethod(m).apply { isAccessible = true }.invoke(act) }
    private fun ui(b: () -> Unit) { var e: Throwable? = null; ins.runOnMainSync { try { b() } catch (t: Throwable) { e = t } }; e?.let { throw it } }

    private fun all(): List<View> { val o = ArrayList<View>(); fun w(v: View) { o += v; if (v is ViewGroup) for (i in 0 until v.childCount) w(v.getChildAt(i)) }; w(act.window.decorView); return o }
    private fun shown() = all().filter { it.isShown }
    private fun texts(): List<String> { var r = emptyList<String>(); ui { r = shown().filterIsInstance<TextView>().map { it.text.toString() } }; return r }
    private fun has(vararg s: String) { val t = texts(); s.forEach { x -> assertTrue("nincs: $x | $t", t.any { it.contains(x) }) } }
    private fun tap(s: String) {
        ui {
            val v = shown().filter { it.isClickable && ((it is TextView && it.text.toString() == s) || it.contentDescription?.toString() == s) }
            assertTrue("nincs gomb: $s | ${shown().filterIsInstance<TextView>().map { it.text }}", v.isNotEmpty())
            v.last().performClick()
        }
        Thread.sleep(250)
    }
    private fun shot(n: String) {
        Thread.sleep(500)
        val d = File(InstrumentationRegistry.getArguments().getString("additionalTestOutputDir") ?: ctx.filesDir.path).apply { mkdirs() }
        ins.uiAutomation.takeScreenshot().let { b -> File(d, "$n.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 90, it) } }
    }
    /** Semmi ne legyen levágva: a szöveg férjen a saját dobozába, és a doboz a képernyőre. */
    private fun fits() = ui {
        for (t in shown().filterIsInstance<TextView>()) {
            val l = t.layout ?: continue
            if (t.text.isEmpty()) continue
            val lim = if (t.maxLines in 1..50) minOf(t.maxLines, l.lineCount) else l.lineCount
            assertTrue("levágva: ${t.text} (${l.lineCount} sor, max ${t.maxLines})", l.lineCount <= lim)
            assertEquals("pontozva: ${t.text}", 0, (0 until l.lineCount).sumOf { l.getEllipsisCount(it) })
            assertTrue("magasság: ${t.text} ${l.height} > ${t.height}", l.height <= t.height - t.paddingTop - t.paddingBottom + 2)
        }
    }
    private fun left(): Int = texts().firstNotNullOf { Regex("még (\\d+):(\\d\\d)").find(it) }.let { it.groupValues[1].toInt() * 60 + it.groupValues[2].toInt() }

    @Test fun a_kartya_gombjai() {
        launch(); shot("01-kezdokepernyo"); panel(); shot("02-kartya-ures"); 
        has("Felsőtest", "30 mp munka, 30 mp pihenő", "Újonc, ma indul", "Indítás", "Kész", "2 perc")
        prefs.edit().putString("wo_days", WorkoutLog(mapOf("$today" to "m")).encode()).commit(); panel()
        shot("03-kartya-2perc"); has("Felsőtest", "Újonc, 1 nap", "Kész", "Visszavonás")
        tap("Kész"); has("Mai kész", "Holnap: Láb és törzs", "Újonc, 1 nap", "Visszavonás"); shot("04-kartya-kesz"); fitsCard()
        assertEquals(1, WorkoutLog.decode(prefs.getString("wo_days", null)).total)
        tap("Visszavonás"); has("Felsőtest", "Újonc, ma indul")
    }
    private fun fitsCard() = fits()

    @Test fun b_edzesora() {
        launch(); panel()
        ui { shown().filterIsInstance<ChevronView>().first().let { (it.parent as View).performClick() } }; Thread.sleep(500)
        has("Felsőtest", "1. hét, 1. edzés", "mellkasi panasznál"); shot("05-terv"); fits()
        tap("Keményebb"); has("3 másodperc le, robbanás fel"); assertEquals(2, prefs.getInt("wo_level", -1)); tap("Alap")
        tap("Indítás, 15 perc"); has("Bemelegítés", "Karkörzés és vállkörzés", "még 15:00", "Szünet", "Következő", "Kilépés"); shot("06-bemelegites"); fits()
        ui { assertTrue("ébren tartás", shown().any { it.keepScreenOn }) }
        repeat(4) { tap("Következő") }
        has("1. kör a 3-ból", "Fekvőtámasz", "Utána: Pihenő"); shot("07-munka"); fits()
        val a = left(); Thread.sleep(6000); assertEquals(6.0, (a - left()).toDouble(), 1.0)
        tap("Szünet"); val p = left(); Thread.sleep(3000); assertEquals(p, left()); has("Folytatás"); tap("Folytatás")
        tap("Következő"); has("Pihenő", "Utána: Medvejárás", "Két lépés előre"); shot("08-piheno")
        // háttér: másik app 20 mp-ig, közben a szakasz is vált
        val b = left(); val t0 = android.os.SystemClock.elapsedRealtime()
        ctx.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(20000)
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(2500)
        val el = (android.os.SystemClock.elapsedRealtime() - t0) / 1000.0
        assertEquals("háttérben csúszott", el, (b - left()).toDouble(), 1.6); shot("09-hatter-utan")
        // félretéve és vissza
        ui { ui_field<WorkoutUi>("workout").hide() }; Thread.sleep(300); ui { call("hidePanel") }; Thread.sleep(400); has("Az edzés fut ›"); shot("10-felreteve"); tap("Az edzés fut ›"); has("kör a 3-ból")
        // az activity újraépül: ugyanott folytatja
        val c = left(); ui { act.recreate() }; Thread.sleep(3000)
        assertEquals("nap nem pipálódott", 0, WorkoutLog.decode(prefs.getString("wo_days", null)).total)
        assertTrue(left() in c - 6..c); has("kör a 3-ból")
    }
    @Suppress("UNCHECKED_CAST") private fun <T> ui_field(n: String): T = MainActivity::class.java.getDeclaredField(n).apply { isAccessible = true }.get(act) as T

    @Test fun c_vegig_es_kozos_naplo() {
        launch(); panel(); tap("Indítás"); repeat(30) { tap("Következő") }
        has("Megvolt", "Újonc, 1 nap", "Holnap: Láb és törzs"); shot("11-megvolt"); tap("Rendben"); has("Mai kész", "Holnap: Láb és törzs")
        assertNull(prefs.getString("wo_run", null))
    }

    @Test fun d_magatol_is_vegiger() {
        // 5 mp-cel a vége előtt járó futás: magától kell bepipálnia
        val now = android.os.SystemClock.elapsedRealtime()
        launch { it.putString("wo_run", WorkoutRun(0, 1, "$today", 893_000, now, System.currentTimeMillis() - now).encode()) }
        Thread.sleep(9000); has("Megvolt"); assertEquals(1, WorkoutLog.decode(prefs.getString("wo_days", null)).total)
    }

    @Test fun e_minden_gyakorlat_kifer() {
        for (n in 1..2) for (lv in 0..2) {
            launch((1..n).associate { today.minusDays(it.toLong()) to "f" }) { it.remove("wo_run").putInt("wo_level", lv) }
            panel(); fits(); tap("Indítás")
            repeat(30) { i -> fits(); if (n == 1 && lv == 1 && i == 6) shot("12-hatralepo-kitores"); if (i < 29) tap("Következő") }
        }
    }

    @Test fun f_felmero() {
        launch((1..5).associate { today.minusDays(it.toLong()) to "f" }) { it.putString("wo_tests", WorkoutTests.encode(emptyMap())) }
        panel(); has("Felmérő", "Négy gyakorlat, számolj", "Újonc, 5 nap"); shot("13-kartya-felmero"); fits()
        tap("Indítás"); repeat(10) { fits(); tap("Következő") }; has("Plank", "Ameddig bírod"); fits(); shot("14-plank"); Thread.sleep(3200)
        tap("Következő"); has("Lazítás"); tap("Következő"); has("Eredmények"); shot("15-urlap")
        ui {
            val e = shown().filterIsInstance<EditText>(); assertEquals(4, e.size)
            assertTrue("plank ideje beírva: ${e[3].text}", e[3].text.toString().toInt() in 3..5)
            listOf("22", "31", "40").forEachIndexed { i, s -> e[i].setText(s) }
        }
        assertEquals("mentés előtt nem kész", 5, WorkoutLog.decode(prefs.getString("wo_days", null)).total)
        tap("Mentés"); has("Megvolt", "Őrvezető, 6 nap"); shot("16-felmero-megvolt"); tap("Rendben"); has("Mai kész", "Holnap: Felsőtest"); shot("17-kartya-hat-csik")
        assertEquals(22, WorkoutTests.decode(prefs.getString("wo_tests", null))["$today"]!!["push"])
    }

    @Test fun g_naplo_es_hosszu_nev() {
        val t = mapOf("${today.minusDays(40)}" to mapOf("push" to 18, "sit" to 25, "sq" to 35, "plank" to 70), "${today.minusDays(10)}" to mapOf("push" to 27, "sit" to 33, "sq" to 48, "plank" to 125))
        launch((1..36).associate { today.minusDays(it.toLong()) to "f" } + (today.minusDays(38) to "m")) { it.putString("wo_tests", WorkoutTests.encode(t)) }
        panel(); has("Főtörzsőrmester, 37 nap", "45 mp munka, 15 mp pihenő"); shot("18-fotorzsormester"); fits()
        ui { shown().filterIsInstance<ChevronView>().first().let { (it.parent as View).performClick() } }; Thread.sleep(400)
        tap("Napló"); has("Főtörzsőrmester", "36 teljes edzés, 37 nap sorozat", "Fekvőtámasz"); shot("19-naplo"); fits()
        ui { shown().filterIsInstance<android.widget.ScrollView>().last().fullScroll(View.FOCUS_DOWN) }; shot("20-felmerok")
        val m = listOf("január", "február", "március", "április", "május", "június", "július", "augusztus", "szeptember", "október", "november", "december")
        val y = today.minusDays(1); if (y.month != today.month) tap("Előző hónap")
        val d = "${m[y.monthValue - 1]} ${y.dayOfMonth}., "
        tap(d + "teljes edzés"); has("35 teljes edzés, 37 nap"); tap(d + "2 perces nap"); has("35 teljes edzés, 36 nap"); tap(d + "üres"); has("36 teljes edzés, 37 nap")
    }

    @Test fun h_vilagos_tema() {
        prefs.edit().putString("theme", "light").commit()
        launch(mapOf(today.minusDays(1) to "f")); panel(); shot("21-vilagos-kartya"); tap("Indítás"); repeat(4) { tap("Következő") }; shot("22-vilagos-ora")
    }
}
