package hu.miki.fokusz

import android.Manifest
import android.accounts.Account
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.CalendarContract
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Calendar
import java.util.TimeZone
import java.util.UUID

/** Mit értett meg a beírt szövegből. Tiszta logika, külön tesztelhető. */
class IrisDraft(
    val type: Type, val text: String = "", val name: String = "", val topic: String = "",
    val due: LocalDate? = null, val time: String? = null,
) {
    enum class Type(val key: String, val label: String) {
        NOTE("jegyzet", "Jegyzet"), CALL("visszahivas", "Visszahívás"), TODO("teendo", "Teendő")
    }

    val empty: Boolean get() = if (type == Type.CALL) name.isEmpty() else text.isEmpty()

    /** „Kovács úr · ajánlat · csütörtök 14:00” */
    fun summary(today: LocalDate): String {
        val whenText = due?.let { dayText(it, today) + (time?.let { t -> " $t" } ?: "") }
        return if (type == Type.CALL) listOfNotNull(name.ifEmpty { "Kit hívj vissza?" }, topic.ifEmpty { null }, whenText).joinToString(" · ")
        else listOf(text.ifEmpty { "Mi a teendő?" }, whenText ?: "nincs határidő").joinToString(" · ")
    }

    /** A naptárba kerülő egysoros JSON. */
    fun json(id: String, created: Long, event: String? = null, eventDay: LocalDate? = null): String {
        val o = JSONObject().put("v", 1).put("id", id).put("tipus", type.key)
        when (type) {
            Type.NOTE -> {
                o.put("szoveg", cut(text, MAX_TEXT))
                if (!event.isNullOrBlank() && eventDay != null) o.put("esemeny", event).put("nap", "$eventDay")
            }
            Type.CALL -> {
                o.put("nev", cut(name, MAX_NAME))
                if (topic.isNotEmpty()) o.put("tema", cut(topic, MAX_TOPIC))
                o.put("esedekes", "${due ?: LocalDate.now()}")
                time?.let { o.put("ora", it) }
            }
            Type.TODO -> {
                o.put("szoveg", cut(text, MAX_TEXT))
                due?.let { o.put("esedekes", "$it") }
            }
        }
        // a naptár HTML-ként is kezelheti a leírást
        return safe(o.put("letrehozva", created))
    }

    val tooLong: Boolean get() = text.length > MAX_TEXT || name.length > MAX_NAME || topic.length > MAX_TOPIC

    companion object {
        const val MAX_TEXT = 700
        const val MAX_NAME = 80
        const val MAX_TOPIC = 120
        private val MONTHS = listOf("január", "február", "március", "április", "május", "június", "július",
            "augusztus", "szeptember", "október", "november", "december")
        private val DAYS = listOf("hétfő", "kedd", "szerda", "csütörtök", "péntek", "szombat", "vasárnap")

        /** [day]: a kézzel átállított nap, ha volt; [noDay]: kézzel levett határidő. */
        fun of(type: Type, raw: String, day: LocalDate? = null, noDay: Boolean = false, now: Calendar = Calendar.getInstance()): IrisDraft {
            val text = raw.trim()
            val today = LocalDateTime.ofInstant(now.toInstant(), now.timeZone.toZoneId()).toLocalDate()
            return when (type) {
                Type.NOTE -> IrisDraft(type, text)
                Type.CALL -> {
                    val comma = text.indexOf(',')
                    // a „Szombati Éva” név, a „szombaton” nap: a névben az -i végű alak nem számít napnak
                    val a = NoteTime.split(if (comma >= 0) text.substring(0, comma) else text, adjectives = false)
                    val b = NoteTime.split(if (comma >= 0) text.substring(comma + 1) else "", adjectives = true)
                    val w = NoteTime.moment("${a.tokens} ${b.tokens}", now)
                    IrisDraft(type, name = a.rest, topic = b.rest, due = day ?: w?.first ?: today, time = w?.second)
                }
                Type.TODO -> {
                    val s = NoteTime.split(text, adjectives = false)
                    val w = NoteTime.moment(s.tokens, now)
                    // az órának nincs külön mezője, ezért olyankor a szöveg marad, ahogy Miki írta
                    IrisDraft(type, text = if (w?.second != null || s.rest.isEmpty()) text else s.rest,
                        due = if (noDay) null else day ?: w?.first)
                }
            }
        }

        /** Egysoros JSON, amiben nincs HTML-ként félreérthető jel. */
        fun safe(o: JSONObject): String = o.toString()
            .replace("<", "\\u003c").replace(">", "\\u003e").replace("&", "\\u0026")

        fun dayText(d: LocalDate, today: LocalDate): String = when (ChronoUnit.DAYS.between(today, d)) {
            0L -> "ma"
            1L -> "holnap"
            in 2L..6L -> DAYS[d.dayOfWeek.value - 1]
            else -> "${MONTHS[d.monthValue - 1]} ${d.dayOfMonth}."
        }

        fun cut(s: String, max: Int): String {
            if (s.length <= max) return s
            val end = if (Character.isHighSurrogate(s[max - 1])) max - 1 else max
            return s.substring(0, end)
        }
    }
}

/**
 * Küldés az IRIS-be a Google-fiók „IRIS” nevű naptárán át. Minden elem előbb a telefonon tárolódik,
 * és csak a sikeres beírás után kerül ki a sorból. Azt, hogy az esemény később ott van-e még, nem nézi.
 */
object Iris {
    const val CALENDAR = "IRIS"
    const val TITLE = "IRIS be"
    const val TITLE_OUT = "IRIS ki"
    private const val OUT = "iris_out"

    enum class Result(val problem: String?) {
        SENT(null),
        NO_PERMISSION("Engedélyezd a Fókusznak a naptárat a telefon beállításaiban."),
        NO_CALENDAR("Az IRIS naptár még nem jött le a telefonra. Kértem a szinkront. Ha pár perc múlva sincs meg: Google Naptár, Beállítások, IRIS, Szinkronizálás be."),
        NOT_SYNCED("Kapcsold be az IRIS naptár szinkronját a Google Naptár beállításaiban."),
        ERROR("A naptár most nem fogadta el, később újra próbálom."),
    }

    private val worker = java.util.concurrent.Executors.newSingleThreadExecutor()
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("fokusz", Context.MODE_PRIVATE)

    fun newId(): String = UUID.randomUUID().toString()

    fun canWrite(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.WRITE_CALENDAR) == PackageManager.PERMISSION_GRANTED &&
            ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** A várakozó elemek: (id, JSON, létrehozva). */
    fun queue(ctx: Context): List<Triple<String, String, Long>> = try {
        val a = JSONArray(prefs(ctx).getString(OUT, null) ?: "[]")
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Triple(o.getString("id"), o.getString("json"), o.getLong("t")) } }
    } catch (_: Exception) { emptyList() }

    private fun store(ctx: Context, q: List<Triple<String, String, Long>>) {
        val a = JSONArray()
        q.forEach { (id, json, t) -> a.put(JSONObject().put("id", id).put("json", json).put("t", t)) }
        prefs(ctx).edit().putString(OUT, a.toString()).commit()
    }

    @Synchronized fun enqueue(ctx: Context, id: String, json: String, created: Long) =
        store(ctx, queue(ctx) + Triple(id, json, created))

    @Synchronized private fun remove(ctx: Context, id: String) = store(ctx, queue(ctx).filter { it.first != id })

    /** Háttérben kiküldi, ami vár. A [done] a fő szálon kívül fut. */
    fun flush(ctx: Context, done: (Result) -> Unit = {}) {
        val app = ctx.applicationContext
        worker.execute { done(try { send(app) } catch (_: Exception) { Result.ERROR }) }
    }

    private class Cal(val id: Long, val account: String, val synced: Boolean)

    private fun named(s: String?) = s?.trim().equals(CALENDAR, ignoreCase = true)

    /** Új naptár csak szinkron után jelenik meg a telefonon, ezért ha hiányzik, minden Google-fiókra kérünk egyet. */
    private fun syncAll(ctx: Context) {
        val now = System.currentTimeMillis()
        if (now - askedAll < 60_000L) return
        askedAll = now
        accounts(ctx).forEach { sync(it) }
    }
    private var askedAll = 0L

    private fun accounts(ctx: Context): Set<String> = try {
        val out = LinkedHashSet<String>()
        ctx.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars.ACCOUNT_NAME),
            "${CalendarContract.Calendars.ACCOUNT_TYPE} = 'com.google'", null, null)?.use { while (it.moveToNext()) it.getString(0)?.let { a -> out += a } }
        out
    } catch (_: Exception) { emptySet() }

    /** Mit lát a telefon: fiókonként a naptárak, hogy kiderüljön, mi hiányzik. */
    fun seen(ctx: Context): String = try {
        val by = LinkedHashMap<String, MutableList<String>>()
        ctx.contentResolver.query(CalendarContract.Calendars.CONTENT_URI, arrayOf(CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.SYNC_EVENTS, CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL,
            CalendarContract.Calendars.ACCOUNT_TYPE), null, null, null)?.use {
            while (it.moveToNext()) by.getOrPut("${it.getString(0)} (${if (it.getString(4) == "com.google") "Google" else it.getString(4)})") { ArrayList() } +=
                (it.getString(1) ?: "névtelen") + (if (it.getInt(2) == 1) "" else ", szinkron ki") + (if (it.getInt(3) >= 500) "" else ", csak olvasható")
        }
        if (by.isEmpty()) "A telefon egyetlen naptárat sem ad át a Fókusznak."
        else by.entries.joinToString("\n\n") { (a, l) -> a + "\n" + l.joinToString("\n") { "– $it" } }
    } catch (e: Exception) { "Nem olvasható: ${e.javaClass.simpleName}" }

    /** Szándékosan nem szűr láthatóságra: Miki telefonján az IRIS naptár rejtett. */
    private fun find(ctx: Context): Cal? {
        val c = CalendarContract.Calendars.CONTENT_URI
        val proj = arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.SYNC_EVENTS, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.NAME)
        val out = ArrayList<Cal>()
        ctx.contentResolver.query(c, proj,
            "${CalendarContract.Calendars.ACCOUNT_TYPE} = 'com.google' AND " +
                "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ${CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR}",
            null, "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} DESC, ${CalendarContract.Calendars._ID} ASC")?.use {
            while (it.moveToNext()) if (named(it.getString(3)) || named(it.getString(4)))
                out += Cal(it.getLong(0), it.getString(1), it.getInt(2) == 1)
        }
        return out.firstOrNull { it.synced } ?: out.firstOrNull()
    }

    /** Minden IRIS nevű naptár azonosítója: ezeket a Fókusz naptárnézetei kihagyják. */
    fun calendarIds(ctx: Context): List<Long> = try {
        val out = ArrayList<Long>()
        ctx.contentResolver.query(CalendarContract.Calendars.CONTENT_URI,
            arrayOf(CalendarContract.Calendars._ID, CalendarContract.Calendars.CALENDAR_DISPLAY_NAME, CalendarContract.Calendars.NAME),
            null, null, null)?.use {
            while (it.moveToNext()) if (named(it.getString(1)) || named(it.getString(2))) out += it.getLong(0)
        }
        out
    } catch (_: Exception) { emptyList() }

    private fun send(ctx: Context): Result {
        if (!canWrite(ctx)) return Result.NO_PERMISSION
        val cal = find(ctx) ?: run { syncAll(ctx); return Result.NO_CALENDAR }
        if (!cal.synced) return Result.NOT_SYNCED
        val q = queue(ctx)
        for ((id, json, created) in q) {
            // ha a beírás után, de a sorból törlés előtt szakadt meg, ne kerüljön be kétszer
            if (!present(ctx, cal.id, id)) {
                val v = ContentValues().apply {
                    put(CalendarContract.Events.CALENDAR_ID, cal.id)
                    put(CalendarContract.Events.TITLE, TITLE)
                    put(CalendarContract.Events.DTSTART, created)
                    put(CalendarContract.Events.DTEND, created + 5 * 60_000L)
                    put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                    put(CalendarContract.Events.AVAILABILITY, CalendarContract.Events.AVAILABILITY_FREE)
                    put(CalendarContract.Events.HAS_ALARM, 0)
                    put(CalendarContract.Events.DESCRIPTION, json)
                }
                val uri = ctx.contentResolver.insert(CalendarContract.Events.CONTENT_URI, v) ?: return Result.ERROR
                if (ContentUris.parseId(uri) <= 0) return Result.ERROR
            }
            remove(ctx, id)
        }
        if (q.isNotEmpty()) sync(cal.account)
        return Result.SENT
    }

    private fun sync(account: String) = try {
        ContentResolver.requestSync(Account(account, "com.google"), CalendarContract.AUTHORITY, Bundle().apply {
            putBoolean(ContentResolver.SYNC_EXTRAS_MANUAL, true)
            putBoolean(ContentResolver.SYNC_EXTRAS_EXPEDITED, true)
        })
    } catch (_: Exception) {}

    private var askedSync = 0L

    /** Az IRIS állapota, a gond szövege (ha van), és a már feltöltött saját elemek azonosítói. */
    fun read(ctx: Context, done: (IrisState?, String?, Set<String>) -> Unit) {
        val app = ctx.applicationContext
        worker.execute {
            try {
                val cal = if (canRead(app)) find(app) else null
                val problem = when {
                    !canRead(app) -> Result.NO_PERMISSION.problem
                    cal == null -> Result.NO_CALENDAR.problem
                    !cal.synced -> Result.NOT_SYNCED.problem
                    else -> null
                }
                if (cal == null) { if (canRead(app)) syncAll(app); done(null, problem, emptySet()); return@execute }
                var state: IrisState? = null
                val up = HashSet<String>()
                val waiting = queue(app).map { it.first }.toSet()
                val seen = HashSet<String>()
                app.contentResolver.query(CalendarContract.Events.CONTENT_URI,
                    arrayOf(CalendarContract.Events.TITLE, CalendarContract.Events.DESCRIPTION, CalendarContract.Events._SYNC_ID),
                    "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.DELETED} = 0", arrayOf("${cal.id}"), null)?.use { c ->
                    while (c.moveToNext()) when (c.getString(0)?.trim()) {
                        TITLE_OUT -> IrisState.parse(c.getString(1))?.let { if (it.updated > (state?.updated ?: -1L)) state = it }
                        TITLE -> ID.find(c.getString(1) ?: "")?.let {
                            seen += it.groupValues[1]
                            if (c.getString(2) != null) up += it.groupValues[1]
                        }
                    }
                }
                // ami már nincs a naptárban és a sorban sem, azt az IRIS átvette és törölte
                IrisLocal(prefs(app)).calls().forEach { if (it.id !in seen && it.id !in waiting) up += it.id }
                val now = System.currentTimeMillis()
                if (now - (state?.updated ?: 0L) > 15 * 60_000L && now - askedSync > 15 * 60_000L) { askedSync = now; sync(cal.account) }
                done(state, problem, up)
            } catch (_: Exception) { done(null, Result.ERROR.problem?.let { "A naptár most nem olvasható." }, emptySet()) }
        }
    }

    private fun canRead(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED
    private val ID = Regex("\"id\"\\s*:\\s*\"([^\"]+)\"")

    private fun present(ctx: Context, cal: Long, id: String): Boolean =
        ctx.contentResolver.query(CalendarContract.Events.CONTENT_URI, arrayOf(CalendarContract.Events._ID),
            "${CalendarContract.Events.CALENDAR_ID} = ? AND ${CalendarContract.Events.DESCRIPTION} LIKE ?",
            arrayOf("$cal", "%$id%"), null)?.use { it.count > 0 } ?: false

    fun day(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()
}
