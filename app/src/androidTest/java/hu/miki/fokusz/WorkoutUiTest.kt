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
        listOf("READ_CALENDAR", "WRITE_CALENDAR", "READ_CONTACTS", "POST_NOTIFICATIONS", "BLUETOOTH_CONNECT").forEach { ins.uiAutomation.grantRuntimePermission(ctx.packageName, "android.permission.$it") }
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

    // ---------- IRIS ----------

    private val sync get() = android.provider.CalendarContract.Calendars.CONTENT_URI.asSync()
    private fun android.net.Uri.asSync() = buildUpon().appendQueryParameter("caller_is_syncadapter", "true")
        .appendQueryParameter("account_name", "proba@example.com").appendQueryParameter("account_type", "com.google").build()

    private fun calendar(name: String, visible: Int, synced: Int): Long = android.content.ContentUris.parseId(ctx.contentResolver.insert(sync, android.content.ContentValues().apply {
        put("account_name", "proba@example.com"); put("account_type", "com.google"); put("name", name); put("calendar_displayName", name)
        put("calendar_access_level", 700); put("ownerAccount", "proba@example.com"); put("visible", visible); put("sync_events", synced)
    })!!)
    private fun dropCalendars() { ctx.contentResolver.delete(sync, null, null) }
    private fun events(cal: Long): List<Map<String, String?>> {
        val f = arrayOf("title", "description", "availability", "dtstart", "dtend", "hasAlarm")
        return ctx.contentResolver.query(android.provider.CalendarContract.Events.CONTENT_URI, f, "calendar_id=?", arrayOf("$cal"), "_id")!!.use { c ->
            generateSequence { if (c.moveToNext()) f.indices.associate { f[it] to c.getString(it) } else null }.toList() }
    }
    private fun meeting(cal: Long, title: String, endedMinAgo: Int) { val n = System.currentTimeMillis(); ctx.contentResolver.insert(android.provider.CalendarContract.Events.CONTENT_URI, android.content.ContentValues().apply {
        put("calendar_id", cal); put("title", title); put("dtstart", n - (endedMinAgo + 30) * 60_000L); put("dtend", n - endedMinAgo * 60_000L); put("eventTimezone", "UTC") }) }
    private fun type(s: String) { ui { ui_field<EditText>("noteInput").setText(s) }; Thread.sleep(200) }
    private fun swipeNote() { ui { MainActivity::class.java.declaredMethods.first { it.name == "openNote" && it.parameterCount == 1 }.apply { isAccessible = true }.invoke(act, null) }; Thread.sleep(700) }
    private fun data(e: Map<String, String?>) = org.json.JSONObject(e["description"]!!)

    @Test fun i_iris_kuldes() {
        dropCalendars(); val iris = calendar("IRIS", 0, 1)
        launch(); swipeNote(); has("Jegyzet", "Visszahívás", "Teendő", "Mentés az IRIS-be", "Keep"); shot("23-jegyzet")
        val t = "Próba a Fókuszból: őű \"idéz\" <b> & jel\nmásodik sor"
        type(t); tap("Mentés az IRIS-be"); Thread.sleep(1500)
        var e = events(iris); assertEquals(1, e.size)
        assertEquals("IRIS be", e[0]["title"]); assertEquals("1", e[0]["availability"]); assertEquals("0", e[0]["hasAlarm"])
        assertEquals(300_000L, e[0]["dtend"]!!.toLong() - e[0]["dtstart"]!!.toLong())
        assertEquals(t, data(e[0]).getString("szoveg")); assertFalse(e[0]["description"]!!.contains(Regex("[<>&\\n]")))
        assertTrue(Iris.queue(ctx).isEmpty())
        swipeNote(); tap("Visszahívás"); type("Kovács úr, ajánlat, csütörtök 14:00"); has("Kovács úr · ajánlat · "); has("14:00"); shot("24-visszahivas"); fits()
        tap("Mentés az IRIS-be"); Thread.sleep(1200)
        swipeNote(); tap("Teendő"); type("Ajánlat kiküldése"); has("Ajánlat kiküldése · nincs határidő"); shot("25-teendo"); fits(); tap("Mentés az IRIS-be"); Thread.sleep(1200)
        e = events(iris); assertEquals(listOf("jegyzet", "visszahivas", "teendo"), e.map { data(it).getString("tipus") })
        assertEquals("Kovács úr", data(e[1]).getString("nev")); assertEquals("14:00", data(e[1]).getString("ora"))
        // ha az IRIS törli, nem írja be újra
        ctx.contentResolver.delete(android.provider.CalendarContract.Events.CONTENT_URI.asSync(), "calendar_id=$iris", null)
        launch(); Thread.sleep(1000); assertEquals(0, events(iris).size)
    }

    @Test fun j_iris_varakozas() {
        dropCalendars(); launch(); swipeNote(); type("Naptár nélkül is megmarad"); tap("Mentés az IRIS-be"); Thread.sleep(1500); shot("26-nincs-naptar")
        assertEquals(1, Iris.queue(ctx).size)
        // a naptár később jön le: magától kimegy, újranyitás nélkül
        val late = calendar("Iris ", 0, 1); assertTrue(Iris.seen(ctx).contains("Iris")); Thread.sleep(22_000); assertEquals(0, Iris.queue(ctx).size); assertEquals(1, events(late).size)
        dropCalendars(); launch { it.putString("iris_out", "[]") }; swipeNote(); type("Még egy"); tap("Mentés az IRIS-be"); Thread.sleep(1500); assertEquals(1, Iris.queue(ctx).size)
        val iris = calendar("IRIS", 0, 0)
        launch(); Thread.sleep(1000); assertEquals(1, Iris.queue(ctx).size); assertEquals(0, events(iris).size)
        swipeNote(); has("1 elem vár küldésre. Kapcsold be az IRIS naptár szinkronját a Google Naptár beállításaiban."); shot("27-nincs-szinkron"); fits()
        ctx.contentResolver.update(android.content.ContentUris.withAppendedId(android.provider.CalendarContract.Calendars.CONTENT_URI, iris).asSync(), android.content.ContentValues().apply { put("sync_events", 1) }, null, null)
        val q = prefs.getString("iris_out", null)
        launch(); Thread.sleep(1200); assertEquals(0, Iris.queue(ctx).size); assertEquals(1, events(iris).size)
        // megszakadt sorból törlés: ugyanaz az elem nem kerül be kétszer
        launch { it.putString("iris_out", q) }; Thread.sleep(1200); assertEquals(0, Iris.queue(ctx).size); assertEquals(1, events(iris).size)
    }

    @Test fun k_iris_hogy_ment() {
        dropCalendars(); val iris = calendar("IRIS", 1, 1); val mine = calendar("Saját", 1, 1)
        meeting(iris, "IRIS be", 5); launch(); Thread.sleep(800)
        assertFalse("IRIS-esemény látszik", texts().any { it.contains("IRIS be") })
        assertNull(Agenda.recentlyEnded(ctx, 90 * 60_000L)); val n = System.currentTimeMillis()
        assertEquals(0, Agenda.begins(ctx, n - 86_400_000, n).size); assertNull(Agenda.between(ctx, n - 7_200_000, n))
        meeting(mine, "Kovács úr & Tsa", 10); launch(); Thread.sleep(800); has("Hogy ment? · Kovács úr & Tsa")
        tap("Hogy ment? · Kovács úr & Tsa"); Thread.sleep(600); shot("28-hogy-ment"); fits(); tap("Mégse"); Thread.sleep(300); has("Hogy ment? · Kovács úr & Tsa")
        tap("Hogy ment? · Kovács úr & Tsa"); type("Érdekli a nyugdíj"); tap("Mentés az IRIS-be"); Thread.sleep(1500)
        assertFalse(texts().any { it.contains("Hogy ment?") })
        val d = data(events(iris).last()); assertEquals("Érdekli a nyugdíj", d.getString("szoveg")); assertEquals("Kovács úr & Tsa", d.getString("esemeny")); assertEquals(Iris.day(n - 40 * 60_000L).toString(), d.getString("nap"))
        dropCalendars()
    }

    @Test fun l_iris_vilagos() {
        prefs.edit().putString("theme", "light").commit(); launch(); swipeNote(); tap("Visszahívás"); type("Kovács úr, ajánlat, csütörtök 14:00"); shot("29-vilagos-visszahivas")
    }

    private fun irisOut(cal: Long, json: String) { val n = System.currentTimeMillis(); ctx.contentResolver.delete(android.provider.CalendarContract.Events.CONTENT_URI.asSync(), "calendar_id=$cal AND title='IRIS ki'", null)
        ctx.contentResolver.insert(android.provider.CalendarContract.Events.CONTENT_URI, android.content.ContentValues().apply { put("calendar_id", cal); put("title", "IRIS ki"); put("dtstart", n); put("dtend", n + 300_000); put("eventTimezone", "UTC"); put("description", json) }) }
    private fun hiv(id: String, nev: String, tema: String, nap: LocalDate, ora: String?) = """{"id":"$id","nev":"$nev","tema":"$tema","esedekes":"$nap"${ora?.let { ",\"ora\":\"$it\"" } ?: ""},"proba":0}"""
    private fun ki(at: Long, vararg h: String) = """{"v":1,"frissitve":$at,"hivasok":[${h.joinToString(",")}],"teendo":4,"honfoglalo":"1. hét · 22K 4/6 beküldve"}"""
    private fun gone(s: String) = assertFalse("még látszik: $s", texts().any { it.contains(s) })

    @Test fun m_iris_kartya() {
        dropCalendars(); val iris = calendar("IRIS", 0, 1); val now = System.currentTimeMillis()
        launch(); panel(); Thread.sleep(500); has("IRIS", "Az IRIS még nem küldött adatot."); shot("30-iris-varja")
        irisOut(iris, ki(now)); panel(); Thread.sleep(500); has("Mára nincs visszahívás.", "4 teendő · 1. hét · 22K 4/6 beküldve"); shot("31-iris-ures")
        irisOut(iris, ki(now, hiv("h1", "Nagy Éva", "ajánlat", today, "14:00"), hiv("h2", "Kiss Béla", "casco megújítás", today.minusDays(1), null), hiv("h3", "Tóth Pál", "", today, "16:30"), hiv("h4", "Szabó Anna", "nyugdíj", today, "17:00"), hiv("h5", "Holnapi Hugó", "", today.plusDays(1), null)))
        panel(); Thread.sleep(500); has("Nagy Éva", "Kiss Béla", "tegnap", "Tóth Pál", "még 1"); gone("Szabó Anna"); gone("Holnapi"); shot("32-iris-kartya"); fits()
        // nincs névjegy: tárcsázó nyílik, visszatérve a három választó vár
        tap("Nagy Éva hívása"); Thread.sleep(1500)
        ctx.startActivity(Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(2000)
        panel(); Thread.sleep(500); has("Elértem", "Időpont lett", "Nem vette fel"); shot("33-iris-hivas-utan"); fits()
        tap("Nem vette fel"); Thread.sleep(1200); gone("Nagy Éva"); has("Szabó Anna")
        val d = events(iris).filter { it["title"] == "IRIS be" }.map { data(it) }.single()
        assertEquals("eredmeny", d.getString("tipus")); assertEquals("h1", d.getString("cel")); assertEquals("nem_vette_fel", d.getString("eredmeny"))
        launch(); panel(); Thread.sleep(500); gone("Nagy Éva")
        // diszkrét mód
        prefs.edit().putBoolean("cal_discreet", true).commit(); panel(); Thread.sleep(500); has("3 visszahívás mára"); gone("Kiss Béla"); shot("34-iris-diszkret")
        // kikapcsolva nem látszik
        prefs.edit().putBoolean("cal_discreet", false).putBoolean("show_iris", false).commit(); panel(); Thread.sleep(500); gone("Kiss Béla")
        dropCalendars()
    }

    @Test fun n_iris_sajat_visszahivas() {
        dropCalendars(); val iris = calendar("IRIS", 0, 1); val now = System.currentTimeMillis()
        irisOut(iris, ki(now - 3 * 86_400_000L)); launch(); swipeNote(); tap("Visszahívás"); type("Kovács úr, ajánlat, ma 23:59"); tap("Mentés az IRIS-be"); Thread.sleep(1500)
        panel(); Thread.sleep(600); has("Kovács úr", "ajánlat", "23:59", "Régi · 3 napja"); shot("35-iris-sajat"); fits()
        // az IRIS átvette (törölte) és azóta frissített: a sajátja a mérvadó
        ctx.contentResolver.delete(android.provider.CalendarContract.Events.CONTENT_URI.asSync(), "calendar_id=$iris", null)
        irisOut(iris, ki(now + 600_000)); panel(); Thread.sleep(600); panel(); Thread.sleep(500); has("Mára nincs visszahívás."); gone("Kovács úr")
        dropCalendars(); prefs.edit().putString("theme", "light").commit()
        val i2 = calendar("IRIS", 0, 1); irisOut(i2, ki(now, hiv("h1", "Nagy Éva", "ajánlat", today, "14:00"))); launch(); panel(); Thread.sleep(500); shot("36-iris-vilagos"); dropCalendars()
    }
}
