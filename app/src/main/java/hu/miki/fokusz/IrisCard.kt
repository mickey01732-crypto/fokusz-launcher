package hu.miki.fokusz

import android.app.Activity
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface
import android.provider.CalendarContract
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** Egy visszahívás a kártyán. */
data class IrisCall(val id: String, val name: String, val topic: String, val due: LocalDate, val time: String?, val tries: Int = 0) {
    /** Ha az IRIS átütemezi vagy újra számolja, ez megváltozik, és a hívás újra megjelenhet. */
    val stamp: String get() = "$due|${time ?: ""}|$tries"
}

/** Az IRIS állapota, ahogy az „IRIS ki” eseményben érkezik. Tiszta logika, külön tesztelhető. */
class IrisState(val updated: Long, val calls: List<IrisCall>, val todos: Int, val game: String) {
    companion object {
        fun parse(description: String?): IrisState? {
            val s = description ?: return null
            val a = s.indexOf('{'); val b = s.lastIndexOf('}')
            if (a < 0 || b <= a) return null
            val body = s.substring(a, b + 1)
            // a naptár HTML-ként is visszaadhatja a leírást
            return read(body) ?: read(body.replace(Regex("<[^>]*>"), "").replace("&quot;", "\"").replace("&#34;", "\"")
                .replace("&#39;", "'").replace("&nbsp;", " ").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&"))
        }

        private fun read(s: String): IrisState? = try {
            val o = JSONObject(s)
            val arr = o.optJSONArray("hivasok") ?: JSONArray()
            IrisState(o.getLong("frissitve"), (0 until arr.length()).mapNotNull { call(arr.optJSONObject(it)) },
                o.optInt("teendo", 0), text(o, "honfoglalo"))
        } catch (_: Exception) { null }

        fun call(o: JSONObject?): IrisCall? = try {
            val name = text(o!!, "nev")
            val id = text(o, "id")
            if (name.isEmpty() || id.isEmpty()) null
            else IrisCall(id, name, text(o, "tema"), LocalDate.parse(o.getString("esedekes")), text(o, "ora").ifEmpty { null }, o.optInt("proba", 0))
        } catch (_: Exception) { null }

        private fun text(o: JSONObject, k: String) = if (o.isNull(k)) "" else o.optString(k).trim()

        /** A mai és elmaradt hívások sorrendben: az IRIS listája és a telefonon felvettek, a már lezártak nélkül. */
        fun due(iris: List<IrisCall>, local: List<IrisCall>, done: Map<String, String>, today: LocalDate): List<IrisCall> {
            val extra = local.filter { l -> iris.none { it.id == l.id || (fold(it.name) == fold(l.name) && it.due == l.due) } }
            return (iris + extra).filter { !it.due.isAfter(today) && done[it.id] != it.stamp }
                .sortedWith(compareBy({ it.due }, { it.time ?: "99" }, { fold(it.name) }))
        }

        /** „Régi · 2 napja”, ha az adat egy napnál régebbi. */
        fun age(updated: Long, now: Long): String? = ((now - updated) / 86_400_000L).takeIf { it >= 1 }?.let { "Régi · $it napja" }

        fun whenText(c: IrisCall, today: LocalDate): String = when {
            c.due == today -> c.time ?: "ma"
            c.due == today.minusDays(1) -> "tegnap"
            else -> IrisDraft.dayText(c.due, today)
        }

        fun footer(todos: Int, game: String): String =
            listOfNotNull(if (todos > 0) "$todos teendő" else null, game.ifEmpty { null }).joinToString(" · ")

        private val TITLES = setOf("ur", "urno", "asszony", "holgy", "neni", "bacsi", "dr", "ifj", "id", "ozv")

        /** Névjegyek név szerint: a megszólítások nem számítanak, minden más szónak benne kell lennie. */
        fun <T> match(all: List<T>, wanted: String, name: (T) -> String): List<T> {
            fun words(s: String) = fold(s).split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
            val w = words(wanted).filter { it !in TITLES }
            if (w.isEmpty()) return emptyList()
            return all.filter { t -> val n = words(name(t)); w.all { it in n } }
        }
    }
}

/** A telefonon tárolt kiegészítés: a saját visszahívások és a már lezárt hívások. */
class IrisLocal(private val prefs: SharedPreferences) {
    private fun arr(k: String) = try { JSONArray(prefs.getString(k, null) ?: "[]") } catch (_: Exception) { JSONArray() }
    private fun list(k: String) = arr(k).let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it) } }
    private fun save(k: String, l: List<JSONObject>) = prefs.edit().putString(k, JSONArray().also { a -> l.forEach { a.put(it) } }.toString()).apply()

    fun add(id: String, json: String) = save(CALLS, list(CALLS) + JSONObject(json).put("id", id))

    fun calls(): List<IrisCall> = list(CALLS).mapNotNull { IrisState.call(it) }

    /**
     * A saját visszahívás addig látszik, amíg az IRIS nem láthatta: [uploaded] szerint fent van a Google-nél,
     * és az IRIS azóta frissített. Az átvételre 5 percet hagyunk.
     */
    fun prune(uploaded: (String) -> Boolean, updated: Long, now: Long) {
        val l = list(CALLS)
        val keep = l.filter { o ->
            if (!o.has("fent") && uploaded(o.getString("id"))) o.put("fent", now)
            !(o.has("fent") && updated > o.getLong("fent") + 5 * 60_000L)
        }
        save(CALLS, keep)
    }

    fun done(): Map<String, String> = list(DONE).associate { it.getString("id") to it.getString("s") }

    fun close(c: IrisCall, now: Long) {
        save(DONE, (list(DONE).filter { it.getString("id") != c.id && now - it.getLong("t") < 60L * 86_400_000L } +
            JSONObject().put("id", c.id).put("s", c.stamp).put("t", now)))
        save(CALLS, list(CALLS).filter { it.getString("id") != c.id })
    }

    /** Akiket hívott, de még nem mondta meg, mi lett. */
    var asking: Set<String>
        get() = prefs.getStringSet(ASK, emptySet()) ?: emptySet()
        set(v) { prefs.edit().putStringSet(ASK, v).apply() }

    companion object {
        const val CALLS = "iris_calls"
        const val DONE = "iris_done"
        const val ASK = "iris_ask"
    }
}

/** A panel IRIS-kártyája. */
class IrisCard(
    private val act: Activity, private val prefs: SharedPreferences,
    private val fMed: Typeface, private val fSemi: Typeface, private val fItal: Typeface,
    private val onCall: (IrisCall) -> Unit, private val onSend: () -> Unit, private val onProblem: () -> Unit,
) {
    val view = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
    private val local = IrisLocal(prefs)
    private val age = label("", 15f, fItal, MainActivity.MUTED2)
    private val rows = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
    private val foot = label("", 16f, fItal, MainActivity.MUTED2).apply { setLineSpacing(0f, 1.1f) }
    private var state: IrisState? = null
    private var problem: String? = null
    private var expanded = false

    init {
        val head = LinearLayout(act).apply { gravity = Gravity.CENTER_VERTICAL; minimumHeight = dp(32) }
        head.addView(label("IRIS", 13f, fSemi, MainActivity.GOLD).apply { letterSpacing = 0.23f }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
        head.addView(age, lp())
        view.addView(head, lp(MATCH_PARENT))
        view.addView(rows, lp(MATCH_PARENT))
        view.addView(foot, lp(MATCH_PARENT).apply { topMargin = dp(10) })
        render()
    }

    fun collapse() { expanded = false }

    /** Friss állapot a naptárból, háttérben. */
    fun refresh() {
        render()
        Iris.read(act) { s, p, uploaded ->
            act.runOnUiThread {
                if (act.isFinishing || act.isDestroyed) return@runOnUiThread
                state = s
                problem = p
                local.prune({ it in uploaded }, s?.updated ?: 0L, System.currentTimeMillis())
                render()
            }
        }
    }

    private fun render() {
        rows.removeAllViews()
        val s = state
        val today = LocalDate.now()
        val due = IrisState.due(s?.calls ?: emptyList(), local.calls(), local.done(), today)
        age.text = s?.let { IrisState.age(it.updated, System.currentTimeMillis()) } ?: ""
        when {
            due.isNotEmpty() && prefs.getBoolean("cal_discreet", false) ->
                rows.addView(label("${due.size} visszahívás mára", 21f, fMed, MainActivity.INK), lp().apply { topMargin = dp(8) })
            due.isNotEmpty() -> {
                val asking = local.asking
                val list = if (expanded) due else due.take(MAX)
                list.forEach { c -> if (c.id in asking) askRow(c) else callRow(c, today) }
                if (due.size > list.size) rows.addView(label("még ${due.size - list.size}", 17f, fMed, MainActivity.MUTED).apply {
                    minHeight = dp(44); gravity = Gravity.CENTER_VERTICAL
                    setOnClickListener { expanded = true; render() }
                }, lp(MATCH_PARENT))
            }
            else -> rows.addView(label(problem ?: if (s == null) "Az IRIS még nem küldött adatot." else "Mára nincs visszahívás.",
                18f, fItal, MainActivity.MUTED).apply { setLineSpacing(0f, 1.1f); if (problem != null) setOnClickListener { onProblem() } }, lp(MATCH_PARENT).apply { topMargin = dp(8) })
        }
        foot.text = s?.let { IrisState.footer(it.todos, it.game) } ?: ""
        foot.visibility = if (foot.text.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun callRow(c: IrisCall, today: LocalDate) {
        val row = LinearLayout(act).apply {
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dp(52)
            contentDescription = "${c.name} hívása"
            setOnClickListener { onCall(c) }
            setOnLongClickListener { ask(c); true }
        }
        val text = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        text.addView(line(c.name, 22f, MainActivity.INK), lp(MATCH_PARENT))
        if (c.topic.isNotEmpty()) text.addView(line(c.topic, 16f, MainActivity.MUTED), lp(MATCH_PARENT).apply { topMargin = dp(2) })
        row.addView(text, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { marginEnd = dp(12) })
        row.addView(label(IrisState.whenText(c, today), 17f, fItal, MainActivity.MUTED), lp())
        rows.addView(row, lp(MATCH_PARENT).apply { topMargin = dp(4) })
    }

    /** Hívás után, vagy hosszú nyomásra: mi lett a vége. */
    fun ask(c: IrisCall) { local.asking = local.asking + c.id; render() }

    private fun askRow(c: IrisCall) {
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        box.addView(line(c.name, 17f, MainActivity.MUTED).apply {
            minHeight = dp(28); gravity = Gravity.CENTER_VERTICAL
            // téves nyomásnál vissza a sorhoz
            setOnClickListener { local.asking = local.asking - c.id; render() }
        }, lp(MATCH_PARENT))
        val row = LinearLayout(act).apply { gravity = Gravity.CENTER_VERTICAL }
        listOf("Elértem" to "elertem", "Időpont lett" to "idopont", "Nem vette fel" to "nem_vette_fel").forEachIndexed { i, (s, key) ->
            if (i > 0) row.addView(label("·", 17f, fMed, MainActivity.MUTED2), lp().apply { marginStart = dp(7); marginEnd = dp(7) })
            row.addView(label(s, 17f, fMed, MainActivity.INK).apply {
                minHeight = dp(44); gravity = Gravity.CENTER_VERTICAL; maxLines = 1
                setOnClickListener { finish(c, key) }
            }, lp())
        }
        box.addView(row, lp(MATCH_PARENT))
        rows.addView(box, lp(MATCH_PARENT).apply { topMargin = dp(4) })
    }

    private fun finish(c: IrisCall, result: String) {
        val now = System.currentTimeMillis()
        val id = Iris.newId()
        Iris.enqueue(act, id, resultJson(id, c.id, result, now), now)
        local.close(c, now)
        local.asking = local.asking - c.id
        render()
        onSend()
    }

    private fun line(s: String, size: Float, color: Int) = label(s, size, fMed, color).apply { isSingleLine = true; ellipsize = TextUtils.TruncateAt.END }
    private fun label(s: String, sizeSp: Float, tf: Typeface, color: Int) = TextView(act).apply {
        text = s; textSize = sizeSp; typeface = tf; setTextColor(color); includeFontPadding = false
    }
    private fun lp(w: Int = WRAP_CONTENT) = LinearLayout.LayoutParams(w, WRAP_CONTENT)
    private fun dp(v: Int): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), act.resources.displayMetrics).toInt()

    companion object {
        const val MAX = 3
        fun resultJson(id: String, target: String, result: String, now: Long): String = IrisDraft.safe(
            JSONObject().put("v", 1).put("id", id).put("tipus", "eredmeny").put("cel", target).put("eredmeny", result).put("letrehozva", now))
    }
}
