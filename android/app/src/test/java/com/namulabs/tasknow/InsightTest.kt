package com.namulabs.tasknow

import org.junit.Assert.*
import org.junit.Test

class InsightTest {
    private val H = 3_600_000L; private val M = 60_000L
    private val day0 = 1_800_000_000_000L / 86_400_000L * 86_400_000L   // 어느 날 0시로 치는 시각
    private fun s(t: Long, pct: Float, chg: Boolean = false, temp: Float = 28f, screen: Boolean = false, mah: Int? = null) = Sample(t, pct, chg, screen, temp, null, mah)
    private fun iv(a: Long, b: Long) = longArrayOf(a, b)
    private val eve = iv(day0 - 6 * H, day0 - 1 * H)          // 18:00 ~ 23:00 화면 켜짐
    private val morning = iv(day0 + 7 * H, day0 + 7 * H + 30 * M)

    @Test fun finds_the_night_and_its_drain() {
        val n = Nights.find(listOf(eve, morning), listOf(s(day0 - 1 * H, 80f), s(day0 + 3 * H, 76f), s(day0 + 7 * H, 72f)), day0, day0 + 9 * H)!!
        assertEquals(day0 - H, n.from); assertEquals(day0 + 7 * H, n.to); assertEquals(1.0, n.rate!!, 0.001); assertEquals(8.0, n.used!!, 0.001); assertFalse(n.charged); assertEquals(0, n.wakes)
    }
    @Test fun a_glance_at_the_clock_does_not_split_it() {
        val n = Nights.find(listOf(eve, iv(day0 + 2 * H, day0 + 2 * H + M), iv(day0 + 4 * H, day0 + 4 * H + 2 * M), morning), emptyList(), day0, day0 + 9 * H)!!
        assertEquals(2, n.wakes); assertEquals(8 * H, n.ms); assertNull(n.rate); assertNull(n.maxTemp)
        val split = Nights.find(listOf(eve, iv(day0 + 4 * H, day0 + 5 * H), morning), emptyList(), day0, day0 + 9 * H)!!
        assertEquals(5 * H, split.ms); assertEquals(0, split.wakes)
    }
    @Test fun says_nothing_when_it_cannot_know() {
        assertNull("no older screen record", Nights.find(listOf(morning), emptyList(), day0, day0 + 9 * H))
        assertNull("no screen record at all", Nights.find(emptyList(), emptyList(), day0, day0 + 9 * H))
        assertNull("too early", Nights.find(listOf(eve), emptyList(), day0, day0 - 2 * H))
        assertNull("used all night", Nights.find(listOf(iv(day0 - 9 * H, day0 + 11 * H)), emptyList(), day0, day0 + 12 * H))
        assertNull("no log near the ends", Nights.find(listOf(eve, morning), listOf(s(day0 + 3 * H, 50f)), day0, day0 + 9 * H)!!.rate)
    }
    @Test fun still_asleep_ends_now() { assertEquals(day0 + 5 * H, Nights.find(listOf(eve), emptyList(), day0, day0 + 5 * H)!!.to) }
    @Test fun charging_night() {
        val n = Nights.find(listOf(eve, morning), listOf(s(day0 - H, 40f, true), s(day0 + H, 100f, true, 41f), s(day0 + 7 * H, 100f, true)), day0, day0 + 9 * H)!!
        assertTrue(n.charged); assertNull(n.rate); assertEquals(6 * H, n.fullMs); assertEquals(8 * H, n.chargedMs); assertEquals(41f, n.maxTemp!!, 0f)
        assertEquals(0, nightWord(n, null).second)
    }
    @Test fun odd_app_of_the_night_comes_first() {
        fun night(d: Int) = Night(day0 - d * 24 * H, day0 - d * 24 * H + 8 * H, 0, 90f, 86f, 0, 0, 30f, 8 * H)
        val all = (0..4).map(::night); val n = all[0]
        val runs = mapOf("music" to all.map { iv(it.from, it.from + 8 * H) }, "odd" to listOf(iv(n.from, n.from + 5 * H)), "short" to listOf(iv(n.from, n.from + M)))
        val a = Nights.apps(n, all.drop(1), runs)
        assertEquals(listOf("odd", "music"), a.map { it.pkg }); assertTrue(a[0].unusual); assertFalse(a[1].unusual); assertEquals(8 * H, a[1].usual)
        assertNull("one other night is not 'usual'", Nights.apps(n, all.subList(1, 2), runs)[0].usual)
        assertEquals(0.5, Nights.usualRate(n, all)!!, 1e-9); assertNull(Nights.usualRate(n, all.take(3)))
    }
    @Test fun nights_over_a_week() {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = day0; set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0); set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0) }
        val z = cal.timeInMillis; val scr = (0..4).map { iv(z - it * 24 * H + 8 * H, z - it * 24 * H + 22 * H) }.reversed()
        assertEquals(4, Nights.recent(scr, emptyList(), z + 10 * H).size)
    }

    // ---- 전후 ----
    private fun line(from: Long, h: Int, start: Float, rate: Float, on: Boolean) = (0..h * 4).map { s(from + it * 15 * M, start - rate * it / 4f, screen = on) }
    @Test fun before_and_after() {
        val t = day0; val b = line(t - 24 * H, 20, 90f, 0.5f, false); val a = line(t + M, 20, 90f, 1.5f, false)
        val c = Changes.compare(b + a, null, t, t + 24 * H)
        assertEquals(Turn.WORSE, c.off); assertEquals(Turn.UNKNOWN, c.on); assertEquals(0.5, c.before.offRate!!, 0.05); assertEquals(1.5, c.after.offRate!!, 0.05)
        assertEquals(Turn.UNKNOWN, Changes.compare(b + a.take(8), null, t, t + 2 * H).off)
        assertEquals(Turn.UNKNOWN, Changes.compare(emptyList(), null, t, t + 2 * H).off)
    }
    @Test fun small_differences_are_the_same() {
        fun j(b: Double, a: Double) = Changes.judge(b, a, 9.0, 9.0, 6.0, 0.3)
        assertEquals(Turn.SAME, j(0.5, 0.7)); assertEquals(Turn.SAME, j(3.0, 3.5)); assertEquals(Turn.BETTER, j(1.5, 0.8)); assertEquals(Turn.WORSE, j(0.4, 0.8))
        assertEquals(Turn.UNKNOWN, Changes.judge(1.0, 3.0, 5.9, 20.0, 6.0, 0.3)); assertEquals(Turn.UNKNOWN, Changes.judge(null, 3.0, 9.0, 20.0, 6.0, 0.3))
    }
    @Test fun marks_survive_odd_names() {
        val l = listOf(Mark(5, "a\tb\nc", null, 3), Mark(6, "Android 16", null, 2), Mark(7, "밝기 낮춤", null, 3))
        val r = Changes.parse(Changes.format(l)); assertEquals(listOf("abc", "Android 16", "밝기 낮춤"), r.map { it.name }); assertEquals(listOf(3, 2, 3), r.map { it.kind })
        assertTrue(Changes.parse("garbage\n\n12\nx\ty").isEmpty()); assertEquals(30, Changes.parse(Changes.format((1..99).map { Mark(it.toLong(), "n$it", null, 3) })).size)
        assertEquals(40, Changes.clean("z".repeat(500)).length)
    }

    // ---- 충전 버릇 ----
    private fun c(from: Float, to: Float, h: Long = 1, temp: Float = 30f, full: Long = 0, start: Long = day0) = ChargeSession(start, start + h * H, from, to, temp, null, full, false)
    @Test fun habits() {
        assertNull(Habits.of(listOf(c(20f, 80f), c(20f, 80f), c(50f, 52f))))
        fun tip(vararg x: ChargeSession) = Habits.of(x.toList()) { 12 }!!.tip
        assertEquals(Tip.GOOD, tip(c(30f, 80f), c(40f, 85f), c(25f, 90f)))
        assertEquals(Tip.HOT, tip(c(30f, 80f, temp = 42f), c(40f, 85f), c(25f, 90f)))
        assertEquals(Tip.STAYS_FULL, tip(c(30f, 100f, 8, full = 6 * H), c(40f, 85f), c(25f, 90f)))
        assertEquals(Tip.LOW, tip(c(5f, 80f), c(40f, 85f), c(25f, 90f))); assertEquals(Tip.TO_FULL, tip(c(30f, 100f), c(40f, 99f), c(25f, 90f)))
        val h = Habits.of(listOf(c(20f, 100f, 8), c(20f, 100f, 8), c(20f, 90f))) { 23 }!!; assertEquals(2, h.night); assertEquals(20, h.avgFrom); assertEquals(96, h.avgTo)
    }

    // ---- 남은 시간 ----
    @Test fun time_left() {
        val now = day0; val fast = listOf(s(now - 2 * H, 60f), s(now - H, 50f), s(now, 40f)); val week = Drain(0.5, 10.0, 20.0, 5.0, 2.0, 50)
        Lasts.left(40f, false, fast, week, now)!!.let { assertTrue(it.recent); assertEquals(4.0, it.hours, 0.01) }
        Lasts.left(40f, false, listOf(s(now - H, 41f), s(now, 40f)), week, now)!!.let { assertFalse(it.recent); assertEquals(20.0, it.hours, 0.01) }
        assertNull(Lasts.left(40f, true, fast, week, now)); assertNull(Lasts.left(40f, false, emptyList(), null, now))
        assertNull(Lasts.left(40f, false, emptyList(), Drain(null, null, 0.0, 0.0, 0.0, 0), now))
        assertEquals(240.0, Lasts.left(90f, false, emptyList(), Drain(null, null, 0.0, 0.0, 0.1, 0), now)!!.hours, 0.0)
    }
    @Test fun plan() {
        assertEquals(100 - 20.0 - 4.0, Lasts.plan(100f, 10.0, 0.5, 10.0, 2.0), 1e-9); assertEquals(0.0, Lasts.plan(100f, 10.0, 0.5, 10.0, 99.0), 1e-9); assertEquals(50.0, Lasts.plan(50f, 10.0, 1.0, -3.0, 2.0), 1e-9)
    }
    @Test fun csv() {
        val t = LogCsv.of(listOf(Sample(0, 55.5f, true, false, 30.1f, -120, null))).trim().lines()
        assertEquals(2, t.size); assertEquals(7, t[1].split(',').size); assertTrue(t[1].endsWith(",55.5,1,0,30.1,-120,"))
    }
    @Test fun both_languages_have_text() {
        Say.ko = false; try { assertEquals("3 min", fmtDur(3 * M)); assertEquals("No record", fmtAgo(0)); assertFalse(Apps.PERMS.any { p -> p.first.any { it in '가'..'힣' } }); assertFalse(Kind.entries.any { k -> k.ko.any { it in '가'..'힣' } }) } finally { Say.ko = true }
        assertEquals("3분", fmtDur(3 * M))
    }
}
