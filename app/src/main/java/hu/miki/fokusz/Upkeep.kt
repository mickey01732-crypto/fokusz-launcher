package hu.miki.fokusz

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer

// ---------- új verzió keresése ----------

object Update {
    private const val REPO = "https://github.com/mickey01732-crypto/fokusz-launcher"
    const val APK_URL = "$REPO/releases/latest/download/fokusz-launcher.apk"
    private val TAG = Regex("""/tag/v(\d+(?:\.\d+)*)$""")

    /** A verzió utolsó száma a build sorszáma, ez dönt. */
    fun build(version: String): Int = version.substringAfterLast('.').toIntOrNull() ?: 0

    fun tagOf(location: String?): String? = location?.let { TAG.find(it)?.groupValues?.get(1) }

    /** A legfrissebb kiadás száma (pl. „1.1.27”), vagy null, ha nem érhető el. Hálózat: háttérszálról hívandó. */
    fun latest(): String? = try {
        val c = URL("$REPO/releases/latest").openConnection() as HttpURLConnection
        c.instanceFollowRedirects = false
        c.connectTimeout = 8000
        c.readTimeout = 8000
        val loc = if (c.responseCode in 300..399) c.getHeaderField("Location") else null
        c.disconnect()
        tagOf(loc)
    } catch (_: Exception) { null }
}

// ---------- mentés és visszaállítás ----------

object Backup {
    private const val FORMAT = "fokusz-mentes"

    /** Gyorsítótár, pillanatnyi állapot és ehhez a telefonhoz kötött azonosítók: nem kerülnek a mentésbe. */
    private fun skip(k: String) = k.startsWith("wx_") || k.startsWith("sun_") || k.startsWith("crash_") ||
        k.startsWith("greet_") || k.startsWith("focus_start") || k.startsWith("focus_end") || k.startsWith("update_") || k.startsWith("iris_") ||
        k in setOf("mkt_data", "mkt_time", "wo_run", "last_error", "enso_pending", "unlock_until", "after_done",
            "cal_asked", "car_connected", "car_snooze_until", "car_dismissed", "car_active_at", "car_lost_at", "panel_widget_id", "panel_widget_label")

    fun export(p: SharedPreferences): String = encode(p.all)

    fun encode(all: Map<String, Any?>): String {
        val data = JSONObject()
        for ((k, v) in all) {
            if (skip(k)) continue
            val o = when (v) {
                is String -> JSONObject().put("t", "s").put("v", v)
                is Boolean -> JSONObject().put("t", "b").put("v", v)
                is Int -> JSONObject().put("t", "i").put("v", v)
                is Long -> JSONObject().put("t", "l").put("v", v)
                is Set<*> -> JSONObject().put("t", "set").put("v", JSONArray(v.map { it.toString() }))
                else -> null
            } ?: continue
            data.put(k, o)
        }
        return JSONObject().put("format", FORMAT).put("v", 1).put("data", data).toString(1)
    }

    /** Előbb az egész fájlt értelmezi, csak utána ír: hibás fájl semmit nem változtat. */
    fun decode(text: String): Map<String, Any> {
        val root = JSONObject(text)
        require(root.optString("format") == FORMAT)
        val data = root.getJSONObject("data")
        val out = LinkedHashMap<String, Any>()
        for (k in data.keys()) {
            if (skip(k)) continue
            val o = data.getJSONObject(k)
            out[k] = when (o.getString("t")) {
                "s" -> o.getString("v")
                "b" -> o.getBoolean("v")
                "i" -> o.getInt("v")
                "l" -> o.getLong("v")
                "set" -> o.getJSONArray("v").let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
                else -> continue
            }
        }
        return out
    }

    /** Az edzésnapló előtti mentés ne törölje a mostani naplót: abban még nem is lehetett. */
    fun keep(k: String, m: Map<String, Any>) = k.startsWith("wo_") && m.keys.none { it.startsWith("wo_") }

    fun import(p: SharedPreferences, text: String): Int {
        val m = decode(text)
        val e = p.edit()
        for (k in p.all.keys) if (!skip(k) && k !in m && !keep(k, m)) e.remove(k)
        for ((k, v) in m) {
            @Suppress("UNCHECKED_CAST")
            when (v) {
                is String -> e.putString(k, v)
                is Boolean -> e.putBoolean(k, v)
                is Int -> e.putInt(k, v)
                is Long -> e.putLong(k, v)
                is Set<*> -> e.putStringSet(k, v as Set<String>)
            }
        }
        e.remove("mkt_time").commit()
        return m.size
    }
}

// ---------- ékezet nélküli keresés ----------

private val MARKS = Regex("\\p{Mn}+")

/** „Üzenetek” → „uzenetek”: így ékezettel és anélkül is megtalálható. */
fun fold(s: String): String = MARKS.replace(Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD), "")
