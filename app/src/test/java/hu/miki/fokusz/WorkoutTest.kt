package hu.miki.fokusz

import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class WorkoutTest {
    private val d0 = LocalDate.of(2027, 1, 10)
    private fun log(vararg p: Pair<Int, String>) = WorkoutLog(p.associate { d0.minusDays(it.first.toLong()).toString() to it.second })

    @Test fun minden_edzes_900_masodperc() {
        for (n in 0 until 60) for (l in 0..2) assertEquals("n=$n", 900, Workout.steps(n, l).sumOf { it.sec })
    }

    @Test fun felmero_a_6_24_48_helyen() {
        assertEquals(listOf(6, 24, 48), (1..200).filter { Workout.kindOf(it - 1) == Workout.Kind.TEST })
        assertEquals(listOf("Felsőtest", "Láb és törzs", "Kondi", "Felsőtest", "Láb és törzs", "Felmérő", "Felsőtest"), (0..6).map { Workout.kindOf(it).title })
        assertEquals("Felsőtest", Workout.kindOf(48).title)
    }

    @Test fun munkaido_hetenkent() {
        assertEquals(listOf(30, 30, 35, 35, 40, 40, 45, 45, 45, 45), (0..9).map { Workout.workSec(it * 6) })
        assertEquals(listOf(30, 35, 35, 40, 40, 45), listOf(11, 12, 23, 24, 35, 36).map { Workout.workSec(it) })
    }

    @Test fun rendes_edzes_menete() {
        val s = Workout.steps(0, 1)
        assertEquals(4 + 24 + 2, s.size)
        assertEquals(12, s.count { it.phase == Workout.Phase.WORK })
        for (i in 4 until 28 step 2) assertEquals(60, s[i].sec + s[i + 1].sec)
        assertEquals("Váll alatt tenyér, mellkas a föld közelébe", s[4].hint)
    }

    @Test fun pipa_visszavonas_csere() {
        var l = log(1 to "f", 2 to "f")
        assertEquals(2, l.total); assertEquals(2, l.streak(d0))
        l = l.with(d0, "m"); assertEquals(2, l.total); assertEquals(3, l.streak(d0))
        l = l.with(d0, "f"); assertEquals(3, l.total); assertEquals(3, l.streak(d0))
        l = l.with(d0, "f"); assertEquals(3, l.total)
        l = l.with(d0, null); assertEquals(2, l.total); assertEquals(2, l.streak(d0))
        assertNull(l.state(d0))
    }

    @Test fun sorozat_szabalyai() {
        assertEquals(0, log().streak(d0))
        assertEquals(1, log(0 to "m").streak(d0))
        assertEquals("egy kihagyás belefér", 3, log(0 to "f", 2 to "f", 3 to "m").streak(d0))
        assertEquals("kettő megszakítja", 1, log(0 to "f", 3 to "f").streak(d0))
        assertEquals("a mai üres nap nem kihagyás", 1, log(2 to "f").streak(d0))
        assertEquals(0, log(3 to "f").streak(d0))
    }

    @Test fun rang_es_csikok() {
        assertEquals(listOf("Újonc", "Újonc", "Őrvezető", "Tizedes", "Hadnagy", "Hadnagy"), listOf(0, 5, 6, 12, 48, 100).map { Workout.rank(it) })
        val six = log(*(0..5).map { it to "f" }.toTypedArray())
        assertEquals(6, six.litChevrons(d0)); assertEquals(0, six.litChevrons(d0.plusDays(1)))
        assertEquals(1, log(1 to "f").litChevrons(d0))
    }

    @Test fun naptar_valtas_es_mentes() {
        assertEquals(listOf("f", "m", null), listOf(null, "f", "m").map { WorkoutLog.nextState(it) })
        val l = log(0 to "f", 4 to "m")
        assertEquals(l.days, WorkoutLog.decode(l.encode()).days)
        assertEquals(0, WorkoutLog.decode("rossz").total)
        assertEquals(0, WorkoutLog.decode("{\"valami\":\"f\"}").total)
    }

    @Test fun ora_a_rendszeridobol() {
        val s = Workout.steps(0, 1)
        var r = WorkoutRun(0, 1, "2027-01-10", 0, 1000, 0)
        assertEquals(0, WorkoutRun.locate(s, r.pos(30_999)).first)
        assertEquals(1, WorkoutRun.locate(s, r.pos(31_000)).first)
        assertEquals("háttér után is pontos", 4, WorkoutRun.locate(s, r.pos(121_000)).first)
        r = r.pause(11_000); assertEquals(10_000, r.pos(999_999))
        r = r.resume(500_000); assertEquals(15_000, r.pos(505_000))
        assertEquals(s.size, WorkoutRun.locate(s, 900_000).first)
        assertEquals(r, WorkoutRun.decode(r.encode(), 505_000, 0))
        assertNull("újraindítás után érvénytelen", WorkoutRun.decode(r.encode(), 505_000, 3_600_000))
    }

    @Test fun biztonsagi_mentes() {
        val t = mapOf("2027-01-10" to mapOf("push" to 20, "sit" to 30, "sq" to 40, "plank" to 90))
        val all = mapOf<String, Any?>("wo_days" to log(0 to "f").encode(), "wo_tests" to WorkoutTests.encode(t), "wo_level" to 2, "wo_run" to "x")
        val back = Backup.decode(Backup.encode(all))
        assertEquals(all - "wo_run", back)
        assertEquals(t, WorkoutTests.decode(back["wo_tests"] as String).toMap())
        assertTrue("régi mentés nem törli a naplót", Backup.keep("wo_days", mapOf("theme" to "dark")))
        assertFalse(Backup.keep("wo_days", back))
    }
}
