package hu.miki.fokusz

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.util.Calendar
import java.util.TimeZone

class IrisTest {
    // 2027. január 4., hétfő 10:00
    private val now = Calendar.getInstance(TimeZone.getTimeZone("Europe/Budapest")).apply { clear(); set(2027, 0, 4, 10, 0, 0) }
    private val today = LocalDate.of(2027, 1, 4)
    private fun call(s: String) = IrisDraft.of(IrisDraft.Type.CALL, s, now = now)
    private fun todo(s: String) = IrisDraft.of(IrisDraft.Type.TODO, s, now = now)
    private fun check(d: IrisDraft, name: String, topic: String, due: String, time: String?) {
        assertEquals(name, d.name); assertEquals(topic, d.topic); assertEquals(due, "${d.due}"); assertEquals(time, d.time)
    }

    @Test fun visszahivas_teljes() {
        val d = call("Kovács úr, ajánlat, csütörtök 14:00")
        check(d, "Kovács úr", "ajánlat", "2027-01-07", "14:00")
        assertEquals("Kovács úr · ajánlat · csütörtök 14:00", d.summary(today))
    }

    @Test fun ora_nelkul_ures() {
        val d = call("Kovács úr, csütörtök")
        check(d, "Kovács úr", "", "2027-01-07", null)
        assertFalse(JSONObject(d.json("x", 1)).has("ora")); assertFalse(JSONObject(d.json("x", 1)).has("tema"))
        check(call("Kovács úr, ajánlat"), "Kovács úr", "ajánlat", "2027-01-04", null)
        check(call("Kovács úr, 9:00"), "Kovács úr", "", "2027-01-05", "09:00")
    }

    @Test fun szombathely_es_vezeteknevek() {
        check(call("Szombathely iroda, bérlet"), "Szombathely iroda", "bérlet", "2027-01-04", null)
        check(call("Nagy Éva, szombathelyi ingatlan, szombaton"), "Nagy Éva", "szombathelyi ingatlan", "2027-01-09", null)
        check(call("Szombati Éva, ajánlat, kedden 9-kor"), "Szombati Éva", "ajánlat", "2027-01-05", "09:00")
        check(call("Maros Anna, mai napra ígért"), "Maros Anna", "napra ígért", "2027-01-04", null)
    }

    @Test fun mashogy_fogalmazva() {
        check(call("Nagy Éva holnap 10-kor"), "Nagy Éva", "", "2027-01-05", "10:00")
        check(call("Tóth Pál, casco, holnapután délután 3 órakor"), "Tóth Pál", "casco", "2027-01-06", "15:00")
        check(call("Kiss Béla, szerdán, nyugdíj, ajánlat"), "Kiss Béla", "nyugdíj, ajánlat", "2027-01-06", null)
        check(call("Kiss Béla, reggel elérhető"), "Kiss Béla", "reggel elérhető", "2027-01-04", null)
        assertTrue(call("holnap").empty)
    }

    @Test fun teendo() {
        val d = todo("Ajánlat kiküldése szerdán")
        assertEquals("Ajánlat kiküldése", d.text); assertEquals("2027-01-06", "${d.due}")
        assertNull(todo("Ajánlat kiküldése").due)
        assertFalse(JSONObject(todo("Ajánlat kiküldése").json("x", 1)).has("esedekes"))
        assertEquals("Keddi anyag nyomtatása", todo("Keddi anyag nyomtatása").text); assertNull(todo("Keddi anyag nyomtatása").due)
        todo("Posta holnap 8:30").let { assertEquals("Posta holnap 8:30", it.text); assertEquals("2027-01-05", "${it.due}") }
    }

    @Test fun kezi_nap() {
        val d = IrisDraft.of(IrisDraft.Type.CALL, "Kovács úr, csütörtök 14:00", LocalDate.of(2027, 1, 20), now = now)
        assertEquals("Kovács úr · január 20. 14:00", d.summary(today))
        assertNull(IrisDraft.of(IrisDraft.Type.TODO, "Posta holnap", noDay = true, now = now).due)
    }

    @Test fun jegyzet_json_epsegben() {
        val t = "Árvíztűrő \"idézett\" <b>&amp;\nmásodik sor \\ / 100%"
        val d = IrisDraft.of(IrisDraft.Type.NOTE, t)
        val j = d.json("abc", 1799150000000, "Kovács úr & Tsa ", LocalDate.of(2027, 1, 5))
        assertFalse(j.contains("\n") || j.contains("<") || j.contains(">") || j.contains("&"))
        val o = JSONObject(j)
        assertEquals(t, o.getString("szoveg")); assertEquals("Kovács úr & Tsa ", o.getString("esemeny")); assertEquals("2027-01-05", o.getString("nap"))
        assertEquals("jegyzet", o.getString("tipus")); assertEquals(1, o.getInt("v")); assertEquals(1799150000000, o.getLong("letrehozva")); assertEquals("abc", o.getString("id"))
        assertFalse(JSONObject(d.json("a", 1)).has("esemeny"))
    }

    @Test fun hossz() {
        assertEquals(700, JSONObject(IrisDraft.of(IrisDraft.Type.NOTE, "ő".repeat(900)).json("a", 1)).getString("szoveg").length)
        assertEquals(80, JSONObject(call("n".repeat(99) + ", " + "t".repeat(200)).json("a", 1)).getString("nev").length)
        assertEquals(120, JSONObject(call("n, " + "t".repeat(200)).json("a", 1)).getString("tema").length)
        assertEquals(699, IrisDraft.cut("a".repeat(699) + "😀", 700).length)
    }
}
