package hu.miki.fokusz

import android.app.AlarmManager
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

// ---------- fókusz-időzítő ----------

object Focus {
    private const val CHANNEL = "fokusz_vege_gong"

    fun start(ctx: Context, minutes: Int) {
        val now = System.currentTimeMillis()
        val end = now + minutes * 60_000L
        ctx.getSharedPreferences("fokusz", Context.MODE_PRIVATE).edit()
            .putLong("focus_start", now).putLong("focus_end", end).apply()
        arm(ctx, end)
    }

    /**
     * Újraindítás törli az ébresztőket: a futó blokkét újra beállítjuk, a közben lejártat lezárjuk.
     * A launcher indulásakor fut, így nem kell hozzá külön engedély.
     */
    fun recover(ctx: Context) {
        val end = ctx.getSharedPreferences("fokusz", Context.MODE_PRIVATE).getLong("focus_end", 0L)
        if (end <= 0L) return
        val late = System.currentTimeMillis() - end
        if (late < 0) arm(ctx, end)
        else if (late > 60_000L) finish(ctx, end, notify = late < 30 * 60_000L)
    }

    /** Lezárja a blokkot: arany pötty arra a napra, amikor véget ért. */
    fun finish(ctx: Context, end: Long, notify: Boolean) {
        val p = ctx.getSharedPreferences("fokusz", Context.MODE_PRIVATE)
        val day = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(end))
        val days = (p.getStringSet("focus_days", emptySet()) ?: emptySet()) + day
        // csak az utolsó ~40 napot őrizzük
        val keep = days.sorted().takeLast(40).toSet()
        p.edit().remove("focus_start").remove("focus_end").putStringSet("focus_days", keep)
            .putBoolean("enso_pending", true).apply()
        if (notify) notifyDone(ctx)
    }

    private fun arm(ctx: Context, end: Long) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = pending(ctx)
        try {
            if (am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pi)
            else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pi)
        } catch (_: SecurityException) {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, end, pi)
        }
    }

    fun stop(ctx: Context) {
        ctx.getSharedPreferences("fokusz", Context.MODE_PRIVATE).edit()
            .remove("focus_start").remove("focus_end").apply()
        ctx.getSystemService(AlarmManager::class.java).cancel(pending(ctx))
    }

    fun end(ctx: Context): Long {
        val e = ctx.getSharedPreferences("fokusz", Context.MODE_PRIVATE).getLong("focus_end", 0L)
        return if (e > System.currentTimeMillis()) e else 0L
    }

    private fun pending(ctx: Context): PendingIntent = PendingIntent.getBroadcast(
        ctx, 7, Intent(ctx, FocusReceiver::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    fun notifyDone(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "Fókuszblokk vége", NotificationManager.IMPORTANCE_HIGH).apply {
                    setSound(null, null)
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 420, 260, 260, 420, 150, 620, 70)
                }
            )
        }
        val open = PendingIntent.getActivity(
            ctx, 8, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("Fókuszblokk vége")
            .setContentText("Szép munka. Tarts egy rövid szünetet.")
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try { nm.notify(7, n) } catch (_: SecurityException) {}
    }
}

class FocusReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent?) {
        Focus.finish(ctx, System.currentTimeMillis(), notify = true)
    }
}

object Chain {
    /** Hétfőtől vasárnapig: volt-e aznap befejezett fókuszblokk. */
    fun week(ctx: Context): Pair<BooleanArray, Int> {
        val days = ctx.getSharedPreferences("fokusz", Context.MODE_PRIVATE)
            .getStringSet("focus_days", emptySet()) ?: emptySet()
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val c = Calendar.getInstance()
        val todayIdx = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7 // hétfő = 0
        c.add(Calendar.DAY_OF_YEAR, -todayIdx)
        val out = BooleanArray(7)
        for (i in 0 until 7) {
            out[i] = fmt.format(c.time) in days
            c.add(Calendar.DAY_OF_YEAR, 1)
        }
        return out to todayIdx
    }
}

// ---------- autós mód (Bluetooth) ----------

/**
 * Autós mód: csak akkor él, ha az autó most tényleg csatlakozik (telefonálás vagy hang).
 * A puszta Bluetooth-kapcsolat (ACL) nem elég: egy közeli, leállított autó is percenként fel-felkapcsolódik.
 */
object Car {
    /** Ennyi szünet után számít új útnak, addig a „Nem vezetek” érvényben marad. */
    const val NEW_TRIP_MS = 20 * 60_000L

    fun address(ctx: Context): String? = prefs(ctx).getString("car_addr", null)

    fun dismissed(ctx: Context): Boolean = prefs(ctx).getBoolean("car_dismissed", false)

    /** Elrejti a kis sort is a következő útig. */
    fun dismiss(ctx: Context) = prefs(ctx).edit().putBoolean("car_dismissed", true)
        .remove("car_active_at").remove("car_lost_at").apply()

    /** Az autós felület csak kézzel nyílik, és legfeljebb 6 óráig marad érvényben. */
    fun activate(ctx: Context, now: Long) = prefs(ctx).edit().putLong("car_active_at", now).remove("car_lost_at").apply()

    fun deactivate(ctx: Context) = prefs(ctx).edit().remove("car_active_at").apply()

    fun active(ctx: Context, now: Long): Boolean {
        val p = prefs(ctx)
        val at = p.getLong("car_active_at", 0L)
        return at > 0L && now - at in 0 until 6 * 60 * 60_000L && !isNewTrip(p.getLong("car_lost_at", 0L), now)
    }

    fun lost(ctx: Context, now: Long) = prefs(ctx).edit().putLong("car_lost_at", now).apply()

    /** Új kapcsolódáskor: elég hosszú szünet után új út kezdődik, a korábbi döntések lejárnak. */
    fun back(ctx: Context, now: Long) {
        if (isNewTrip(prefs(ctx).getLong("car_lost_at", 0L), now))
            prefs(ctx).edit().remove("car_dismissed").remove("car_active_at").remove("car_lost_at").apply()
    }

    fun isNewTrip(lostAt: Long, now: Long) = lostAt > 0L && now - lostAt >= NEW_TRIP_MS

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("fokusz", Context.MODE_PRIVATE)
}

/** Az élő Bluetooth-állapot: a rendszertől kérdezi, nem emlékezetből mondja. */
class CarLink(ctx: Context, private val onChange: () -> Unit) {
    private val app = ctx.applicationContext
    private val adapter = app.getSystemService(android.bluetooth.BluetoothManager::class.java)?.adapter
    private val proxies = HashMap<Int, BluetoothProfile>()
    private var opened = false
    private var closed = false

    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (closed) { adapter?.closeProfileProxy(profile, proxy); return }
            proxies[profile] = proxy
            onChange()
        }
        override fun onServiceDisconnected(profile: Int) { proxies.remove(profile); if (!closed) onChange() }
    }

    fun open() {
        if (opened || closed || adapter == null) return
        try {
            val a = adapter.getProfileProxy(app, listener, BluetoothProfile.HEADSET)
            val b = adapter.getProfileProxy(app, listener, BluetoothProfile.A2DP)
            opened = a || b
        } catch (_: Exception) {}
    }

    fun connected(address: String): Boolean = try {
        adapter != null && adapter.isEnabled && proxies.values.any { p ->
            p.connectedDevices.any { it.address == address }
        }
    } catch (_: Exception) { false } // nincs engedély vagy épp újraindul a Bluetooth: inkább ne jelenjen meg

    fun close() {
        closed = true
        proxies.forEach { (k, v) -> try { adapter?.closeProfileProxy(k, v) } catch (_: Exception) {} }
        proxies.clear()
    }
}

/** Csak a kapcsolat idejét jegyzi fel; azt, hogy látszik-e az autós felület, a CarLink dönti el. */
class CarReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val addr = Car.address(ctx) ?: return
        @Suppress("DEPRECATION")
        val dev: BluetoothDevice? = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        if (dev?.address != addr) return
        when (intent.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> Car.back(ctx, System.currentTimeMillis())
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> Car.lost(ctx, System.currentTimeMillis())
            else -> return
        }
        ctx.sendBroadcast(Intent("hu.miki.fokusz.CAR_CHANGED").setPackage(ctx.packageName))
    }
}

// ---------- időjárás (Békéscsaba, Open-Meteo) ----------

object Weather {
    private const val URL_STR =
        "https://api.open-meteo.com/v1/forecast?latitude=46.68&longitude=21.09" +
            "&current=temperature_2m,weather_code" +
            "&daily=temperature_2m_max,temperature_2m_min,weather_code,sunrise,sunset&forecast_days=2" +
            "&timezone=Europe%2FBudapest"

    fun cached(ctx: Context): String? {
        val p = ctx.getSharedPreferences("fokusz", Context.MODE_PRIVATE)
        val age = System.currentTimeMillis() - p.getLong("wx_time", 0)
        return if (age < 3 * 60 * 60_000L) p.getString("wx_text", null) else null
    }

    /** Az aktuális időjárás WMO-kódja, ha friss (különben -1). */
    fun code(ctx: Context): Int {
        val p = ctx.getSharedPreferences("fokusz", Context.MODE_PRIVATE)
        val age = System.currentTimeMillis() - p.getLong("wx_time", 0)
        return if (age < 3 * 60 * 60_000L) p.getInt("wx_code", -1) else -1
    }

    /** A mai napkelte és napnyugta (ms). Ha nincs adat, téli/nyári közelítés. */
    fun sun(ctx: Context): Pair<Long, Long> {
        val p = ctx.getSharedPreferences("fokusz", Context.MODE_PRIVATE)
        val rise = p.getLong("sun_rise", 0)
        val set = p.getLong("sun_set", 0)
        val c = Calendar.getInstance()
        fun today(ms: Long): Long {
            val k = Calendar.getInstance().apply { timeInMillis = ms }
            val t = c.clone() as Calendar
            t.set(Calendar.HOUR_OF_DAY, k.get(Calendar.HOUR_OF_DAY)); t.set(Calendar.MINUTE, k.get(Calendar.MINUTE))
            t.set(Calendar.SECOND, 0); t.set(Calendar.MILLISECOND, 0)
            return t.timeInMillis
        }
        if (rise > 0 && set > 0) return today(rise) to today(set)
        // nincs adat: közelítés a hónap alapján (Békéscsaba)
        val m = c.get(Calendar.MONTH) // 0..11
        val riseH = floatArrayOf(7.4f, 6.9f, 6.0f, 6.0f, 5.2f, 4.8f, 5.0f, 5.6f, 6.3f, 7.0f, 6.7f, 7.3f)[m]
        val setH = floatArrayOf(16.3f, 17.0f, 17.7f, 19.4f, 20.1f, 20.6f, 20.5f, 19.8f, 18.8f, 17.8f, 16.2f, 15.9f)[m]
        fun at(h: Float): Long {
            val t = c.clone() as Calendar
            t.set(Calendar.HOUR_OF_DAY, h.toInt()); t.set(Calendar.MINUTE, ((h % 1) * 60).toInt())
            t.set(Calendar.SECOND, 0); t.set(Calendar.MILLISECOND, 0)
            return t.timeInMillis
        }
        return at(riseH) to at(setH)
    }

    fun tomorrow(ctx: Context): String? {
        val p = ctx.getSharedPreferences("fokusz", Context.MODE_PRIVATE)
        val age = System.currentTimeMillis() - p.getLong("wx_time", 0)
        return if (age < 12 * 60 * 60_000L) p.getString("wx_tomorrow", null) else null
    }

    fun refreshIfStale(ctx: Context, done: (String?) -> Unit) {
        val p = ctx.getSharedPreferences("fokusz", Context.MODE_PRIVATE)
        if (System.currentTimeMillis() - p.getLong("wx_time", 0) < 30 * 60_000L) return
        Thread {
            try {
                val c = URL(URL_STR).openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 8000
                val body = c.inputStream.bufferedReader().use { it.readText() }
                c.disconnect()
                val json = JSONObject(body)
                val cur = json.getJSONObject("current")
                val t = cur.getDouble("temperature_2m").roundToInt()
                val text = "$t° ${describe(cur.getInt("weather_code"))}"
                var tomorrow: String? = null
                var rise = 0L
                var set = 0L
                json.optJSONObject("daily")?.let { d ->
                    try {
                        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm", Locale.US)
                        f.timeZone = java.util.TimeZone.getTimeZone("Europe/Budapest")
                        rise = f.parse(d.getJSONArray("sunrise").getString(0))?.time ?: 0L
                        set = f.parse(d.getJSONArray("sunset").getString(0))?.time ?: 0L
                    } catch (_: Exception) {}
                    val mx = d.getJSONArray("temperature_2m_max")
                    val mn = d.getJSONArray("temperature_2m_min")
                    val wc = d.getJSONArray("weather_code")
                    if (mx.length() > 1) {
                        tomorrow = "${mn.getDouble(1).roundToInt()}–${mx.getDouble(1).roundToInt()}° · ${describe(wc.getInt(1))}"
                    }
                }
                p.edit().putString("wx_text", text).putString("wx_tomorrow", tomorrow)
                    .putInt("wx_code", cur.getInt("weather_code"))
                    .also { e -> if (rise > 0 && set > 0) e.putLong("sun_rise", rise).putLong("sun_set", set) }
                    .putLong("wx_time", System.currentTimeMillis()).apply()
                done(text)
            } catch (_: Exception) {
                done(null)
            }
        }.start()
    }

    private fun describe(code: Int) = when (code) {
        0 -> "derült"
        1 -> "többnyire derült"
        2 -> "részben felhős"
        3 -> "borús"
        45, 48 -> "ködös"
        51, 53, 55 -> "szitálás"
        56, 57, 66, 67 -> "ónos eső"
        61, 63 -> "eső"
        65 -> "erős eső"
        71, 73, 75, 77 -> "havazás"
        80, 81, 82 -> "zápor"
        85, 86 -> "hózápor"
        95 -> "zivatar"
        96, 99 -> "jégeső"
        else -> ""
    }
}

// ---------- következő naptáresemény ----------

data class NextEvent(val id: Long, val begin: Long, val end: Long, val title: String, val location: String?,
    /** A naptárbeli cím változtatás nélkül. */ val rawTitle: String? = null)

object Agenda {
    /** Az IRIS postaláda-naptár sosem jelenhet meg találkozóként, akkor sem, ha láthatóvá válik. */
    private fun notIris(ctx: Context): String = Iris.calendarIds(ctx).takeIf { it.isNotEmpty() }
        ?.joinToString(",", " AND ${CalendarContract.Instances.CALENDAR_ID} NOT IN (", ")") ?: ""

    /** Az utoljára véget ért (nem egész napos) esemény az elmúlt [window] ms-ban. */
    fun recentlyEnded(ctx: Context, window: Long): NextEvent? {
        val now = System.currentTimeMillis()
        val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(b, now - window - 12 * 60 * 60_000L)
        ContentUris.appendId(b, now)
        val proj = arrayOf(
            CalendarContract.Instances.EVENT_ID, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
            CalendarContract.Instances.TITLE, CalendarContract.Instances.EVENT_LOCATION,
        )
        val sel = "${CalendarContract.Instances.ALL_DAY} = 0 AND " +
            "${CalendarContract.Instances.VISIBLE} = 1 AND " +
            "${CalendarContract.Instances.END} > ? AND ${CalendarContract.Instances.END} <= ? AND " +
            "${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED}" + notIris(ctx)
        return try {
            ctx.contentResolver.query(
                b.build(), proj, sel, arrayOf((now - window).toString(), now.toString()),
                "${CalendarContract.Instances.END} DESC",
            )?.use { c ->
                if (!c.moveToFirst()) null
                else NextEvent(
                    c.getLong(0), c.getLong(1), c.getLong(2),
                    c.getString(3)?.trim().orEmpty().ifEmpty { "Találkozó" },
                    c.getString(4)?.trim()?.takeIf { it.isNotEmpty() },
                    c.getString(3),
                )
            }
        } catch (_: Exception) { null }
    }

    /** A [from]–[to] között kezdődő (nem egész napos) események kezdőidőpontjai. */
    fun begins(ctx: Context, from: Long, to: Long): List<Long> {
        val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(b, from)
        ContentUris.appendId(b, to)
        val sel = "${CalendarContract.Instances.ALL_DAY} = 0 AND " +
            "${CalendarContract.Instances.VISIBLE} = 1 AND " +
            "${CalendarContract.Instances.BEGIN} >= ? AND " +
            "${CalendarContract.Instances.BEGIN} < ? AND " +
            "${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED}" + notIris(ctx)
        val out = mutableListOf<Long>()
        try {
            ctx.contentResolver.query(
                b.build(), arrayOf(CalendarContract.Instances.BEGIN), sel,
                arrayOf(from.toString(), to.toString()), "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { c -> while (c.moveToNext()) out.add(c.getLong(0)) }
        } catch (_: Exception) {}
        return out
    }

    fun next(ctx: Context): NextEvent? {
        val now = System.currentTimeMillis()
        return between(ctx, now, now + 24 * 60 * 60_000L)
    }

    /** Az első (nem egész napos) esemény, ami [from] után ér véget és [to] előtt kezdődik. */
    fun between(ctx: Context, from: Long, to: Long): NextEvent? {
        val b = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(b, from - 12 * 60 * 60_000L)
        ContentUris.appendId(b, to)
        val proj = arrayOf(
            CalendarContract.Instances.EVENT_ID,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.EVENT_LOCATION,
        )
        val sel = "${CalendarContract.Instances.ALL_DAY} = 0 AND " +
            "${CalendarContract.Instances.VISIBLE} = 1 AND " +
            "${CalendarContract.Instances.END} > ? AND " +
            "${CalendarContract.Instances.BEGIN} < ? AND " +
            "${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != ${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED}" + notIris(ctx)
        val args = arrayOf(from.toString(), to.toString())
        return try {
            ctx.contentResolver.query(
                b.build(), proj, sel, args, "${CalendarContract.Instances.BEGIN} ASC",
            )?.use { c ->
                if (!c.moveToFirst()) null
                else NextEvent(
                    c.getLong(0), c.getLong(1), c.getLong(2),
                    c.getString(3)?.trim().orEmpty().ifEmpty { "Esemény" },
                    c.getString(4)?.trim()?.takeIf { it.isNotEmpty() },
                    c.getString(3),
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    fun dayBounds(offsetDays: Int): Pair<Long, Long> {
        val c = Calendar.getInstance()
        c.add(Calendar.DAY_OF_YEAR, offsetDays)
        c.set(Calendar.HOUR_OF_DAY, 0); c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
        val start = c.timeInMillis
        c.add(Calendar.DAY_OF_YEAR, 1)
        return start to c.timeInMillis
    }

    fun short(e: NextEvent, discreet: Boolean): String {
        val hm = SimpleDateFormat("H:mm", Locale("hu")).format(Date(e.begin))
        val place = e.location?.substringBefore(',')?.trim()
        return if (discreet) "$hm · ${place ?: "esemény"}"
        else "$hm · ${e.title}" + (place?.let { ", $it" } ?: "")
    }

    fun format(e: NextEvent, discreet: Boolean): String {
        val now = System.currentTimeMillis()
        val hm = SimpleDateFormat("H:mm", Locale("hu")).format(Date(e.begin))
        val today = Calendar.getInstance()
        val day = Calendar.getInstance().apply { timeInMillis = e.begin }
        val time = when {
            e.begin <= now -> "Most"
            day.get(Calendar.DAY_OF_YEAR) != today.get(Calendar.DAY_OF_YEAR) -> "Holnap $hm"
            else -> hm
        }
        val place = e.location?.substringBefore(',')?.trim()
        return if (discreet) "$time · ${place ?: "esemény"}"
        else "$time · ${e.title}" + (place?.let { ", $it" } ?: "")
    }
}
