package hu.miki.fokusz

import org.json.JSONObject
import java.time.LocalDate

/** A reggeli edzés programja és szabályai. Nincs benne Android-felület, ezért külön tesztelhető. */
object Workout {
    const val SESSIONS = 48
    const val PER_WEEK = 6
    const val TOTAL_SEC = 900
    const val ROUNDS = 3
    const val PLANK_MAX = 180

    enum class Kind(val title: String) { UPPER("Felsőtest"), LEGS("Láb és törzs"), COND("Kondi"), TEST("Felmérő") }
    enum class Phase { WARM, WORK, REST, COOL }

    val LEVELS = listOf("Könnyebb", "Alap", "Keményebb")
    val RANKS = listOf("Újonc", "Őrvezető", "Tizedes", "Szakaszvezető", "Őrmester", "Törzsőrmester",
        "Főtörzsőrmester", "Zászlós", "Hadnagy")
    const val WARNING = "Éles fájdalomnál, szédülésnél vagy mellkasi panasznál állj meg."
    const val MINI = "20 guggolás\n10 fekvőtámasz\n30 mp plank"

    class Exercise(val name: String, vararg val hints: String)

    class Step(val name: String, val sec: Int, val phase: Phase, val hint: String, val round: Int = 0)

    private val UPPER = listOf(
        Exercise("Fekvőtámasz", "Térden, egyenes derékkal", "Váll alatt tenyér, mellkas a föld közelébe", "3 másodperc le, robbanás fel"),
        Exercise("Medvejárás", "Négykézláb, térd 2 centire a földtől, tartsd", "Két lépés előre, két lépés hátra", "Járás, közben a térd végig alacsonyan"),
        Exercise("Szűk fekvőtámasz", "Térden, könyök a test mellett", "Tenyerek vállszélességen belül, könyök hátrafelé", "Lent 2 másodperc megállás"),
        Exercise("Fordított hóangyal", "Hason, csak a karok emelkednek", "Hason, mellkas fent, karok körben fejtől csípőig", "A láb is végig a levegőben"),
    )
    private val LEGS = listOf(
        Exercise("Guggolás", "Fél mélységig, lassan", "Comb vízszintesig, sarok a földön", "Guggolásból felugrás"),
        Exercise("Hátralépő kitörés", "Kis lépés, falnál támaszkodva", "Váltott láb, hátsó térd a föld fölé", "Alul 2 másodperc megállás"),
        Exercise("Plank", "Alkaron és térden", "Alkaron, fenék és has feszes", "Alkaron, felváltva emelt lábbal"),
        Exercise("Csípőemelés", "Háton, két lábbal, lassan", "Fent 1 másodperc szorítás", "Egy lábbal, félidőben csere"),
    )
    private val COND = listOf(
        Exercise("Négyütemű", "Guggolás, kilépés plankba, vissza, felállás", "Guggolás, hátraugrás plankba, vissza, felállás", "Fekvőtámasszal és felugrással"),
        Exercise("Hegymászó", "Lassú, lépésben", "Egyenletes, gyors térdhúzás", "Teljes sebesség"),
        Exercise("Guggoló tartás", "Háttal a falnak, magasabban", "Háttal a falnak, térd derékszögben", "Fal nélkül, karok előre"),
        Exercise("Helyben futás", "Menetelés magas térddel", "Futás csípőig emelt térddel", "Sprint tempó"),
    )

    /** A felmérő négy eredménye: kulcs, név, egység. */
    class TestItem(val key: String, val name: String, val unit: String)
    val TESTS = listOf(
        TestItem("push", "Fekvőtámasz", "db"), TestItem("sit", "Felülés", "db"),
        TestItem("sq", "Guggolás", "db"), TestItem("plank", "Plank", "mp"),
    )

    /** n: hány teljes edzés van már meg, tehát a soron következő 0-tól számozva. */
    fun kindOf(n: Int): Kind = when {
        n == 5 || n == 23 || n == 47 -> Kind.TEST
        else -> listOf(Kind.UPPER, Kind.LEGS, Kind.COND)[n % 3]
    }

    fun workSec(n: Int): Int = 30 + 5 * minOf(3, n / 12)

    fun exercises(k: Kind): List<Exercise> = when (k) {
        Kind.UPPER -> UPPER
        Kind.LEGS -> LEGS
        Kind.COND -> COND
        Kind.TEST -> emptyList()
    }

    fun rank(total: Int): String = RANKS[minOf(RANKS.size - 1, total / PER_WEEK)]

    /** „1. hét, 3. edzés”, a program után „49. edzés, ráadás”. */
    fun position(n: Int): String =
        if (n < SESSIONS) "${n / PER_WEEK + 1}. hét, ${n % PER_WEEK + 1}. edzés" else "${n + 1}. edzés, ráadás"

    fun load(n: Int): String = if (kindOf(n) == Kind.TEST) "Négy gyakorlat, számolj"
        else "${workSec(n)} mp munka, ${60 - workSec(n)} mp pihenő"

    fun steps(n: Int, level: Int): List<Step> {
        val out = ArrayList<Step>()
        for (w in listOf("Karkörzés és vállkörzés", "Csípőkörzés és törzsfordítás", "Lassú guggolás", "Menetelés magas térddel"))
            out += Step(w, 30, Phase.WARM, "Bemelegítés")
        val k = kindOf(n)
        if (k == Kind.TEST) {
            for (t in TESTS.take(3)) {
                out += Step(t.name, 60, Phase.WORK, "Annyi szabályos ismétlés, amennyi megy. Számolj!")
                out += Step("Pihenő", 120, Phase.REST, "Jegyezd meg a számot")
            }
            out += Step("Plank", PLANK_MAX, Phase.WORK, "Ameddig bírod. Ha leteszed, nyomd meg a Következőt, az időt beírom.")
            out += Step("Lazítás", 60, Phase.COOL, "Mély légzés, nyújtás")
        } else {
            val w = workSec(n)
            for (r in 1..ROUNDS) for (e in exercises(k)) {
                out += Step(e.name, w, Phase.WORK, e.hints[level.coerceIn(0, 2)], r)
                out += Step("Pihenő", 60 - w, Phase.REST, "Lélegezz", r)
            }
            out += Step("Mellkas- és vállnyújtás", 30, Phase.COOL, "Levezetés")
            out += Step("Comb- és csípőnyújtás", 30, Phase.COOL, "Levezetés, mély légzés")
        }
        return out
    }
}

/** Az egyetlen közös napló: nap → „f” (teljes) vagy „m” (2 perces). Minden szám ebből számolódik. */
class WorkoutLog(val days: Map<String, String>) {
    val total: Int get() = days.values.count { it == FULL }

    fun state(day: LocalDate): String? = days[day.toString()]

    fun with(day: LocalDate, state: String?): WorkoutLog =
        WorkoutLog(if (state == null) days - day.toString() else days + (day.toString() to state))

    /** A bejegyzett napok visszafelé. Egy kihagyott nap belefér, kettő egymás után megszakítja; a mai üres nap nem kihagyás. */
    fun streak(today: LocalDate): Int {
        var d = if (state(today) != null) today else today.minusDays(1)
        var n = 0
        var miss = 0
        while (miss < 2) {
            if (state(d) != null) { n++; miss = 0 } else miss++
            d = d.minusDays(1)
        }
        return n
    }

    /** Hány rangcsík arany ezen a héten; a hetedik lépés előtt a teli hat még látszik aznap. */
    fun litChevrons(today: LocalDate): Int {
        val r = total % Workout.PER_WEEK
        return if (r == 0 && total > 0 && state(today) == FULL) Workout.PER_WEEK else r
    }

    fun encode(): String = JSONObject().also { o -> days.toSortedMap().forEach { (k, v) -> o.put(k, v) } }.toString()

    companion object {
        const val FULL = "f"
        const val MINI = "m"

        /** Naptári javítás: üres → teljes → 2 perces → üres. */
        fun nextState(s: String?): String? = when (s) { null -> FULL; FULL -> MINI; else -> null }

        fun decode(s: String?): WorkoutLog {
            val m = HashMap<String, String>()
            try {
                val o = JSONObject(s ?: "{}")
                for (k in o.keys()) {
                    val v = o.optString(k)
                    if ((v == FULL || v == MINI) && isDay(k)) m[k] = v
                }
            } catch (_: Exception) {}
            return WorkoutLog(m)
        }

        fun isDay(k: String) = try { LocalDate.parse(k); true } catch (_: Exception) { false }
    }
}

/**
 * Egy futó edzés. A helyzet mindig a rendszer órájából (elapsedRealtime) számolódik, nem lépésenként gyűlik,
 * ezért háttérben és a folyamat újraindulása után sem csúszik el.
 */
data class WorkoutRun(
    val n: Int, val level: Int, val day: String,
    val base: Long, val anchor: Long, val boot: Long,
    val paused: Boolean = false, val plank: Int = -1,
) {
    fun pos(now: Long): Long = if (paused) base else base + (now - anchor)

    fun pause(now: Long) = copy(base = pos(now), anchor = now, paused = true)
    fun resume(now: Long) = copy(anchor = now, paused = false)
    fun jump(to: Long, now: Long) = copy(base = to, anchor = now, paused = false)

    fun encode(): String = JSONObject().put("n", n).put("l", level).put("d", day).put("b", base).put("a", anchor)
        .put("t", boot).put("p", paused).put("k", plank).toString()

    companion object {
        /** null, ha nincs, hibás, vagy azóta újraindult a telefon. */
        fun decode(s: String?, now: Long, boot: Long): WorkoutRun? = try {
            val o = JSONObject(s!!)
            WorkoutRun(o.getInt("n"), o.getInt("l"), o.getString("d"), o.getLong("b"), o.getLong("a"), o.getLong("t"),
                o.getBoolean("p"), o.getInt("k")).takeIf {
                it.anchor <= now && kotlin.math.abs(it.boot - boot) < 5 * 60_000L && WorkoutLog.isDay(it.day)
            }
        } catch (_: Exception) { null }

        /** Melyik lépésnél jár: (sorszám, a lépés kezdete ms-ben). A végén a sorszám a lépések száma. */
        fun locate(steps: List<Workout.Step>, pos: Long): Pair<Int, Long> {
            var start = 0L
            steps.forEachIndexed { i, s ->
                val end = start + s.sec * 1000L
                if (pos < end) return i to start
                start = end
            }
            return steps.size to start
        }
    }
}

/** A felmérők eredményei: nap → (kulcs → érték). */
object WorkoutTests {
    fun decode(s: String?): Map<String, Map<String, Int>> {
        val out = java.util.TreeMap<String, Map<String, Int>>()
        try {
            val o = JSONObject(s ?: "{}")
            for (d in o.keys()) if (WorkoutLog.isDay(d)) {
                val r = o.getJSONObject(d)
                out[d] = Workout.TESTS.associate { it.key to r.optInt(it.key, 0) }
            }
        } catch (_: Exception) {}
        return out
    }

    fun encode(m: Map<String, Map<String, Int>>): String = JSONObject().also { o ->
        m.forEach { (d, r) -> o.put(d, JSONObject().also { j -> r.forEach { (k, v) -> j.put(k, v) } }) }
    }.toString()
}
