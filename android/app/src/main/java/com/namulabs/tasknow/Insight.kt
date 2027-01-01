package com.namulabs.tasknow

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/*
 * 기록에서 뽑아내는 이야기: 어젯밤 · 바꾸기 전후 · 충전 버릇 · 남은 시간. Android 와 무관한 계산만 (단위 시험).
 * 자료가 모자라면 숫자를 지어내지 않고 null.
 */
private const val MIN = 60_000L
private const val HOUR = 3_600_000L

// =================== 어젯밤 ===================
/** 밤새 화면이 꺼져 있던 가장 긴 구간 (시계를 잠깐 본 것은 이어서 셈). wakes = 그 사이 화면이 켜진 횟수 */
class Night(val from: Long, val to: Long, val wakes: Int, val pctFrom: Float?, val pctTo: Float?, val chargedMs: Long, val fullMs: Long,
            val maxTemp: Float?, private val spanMs: Long) {
    val ms get() = to - from
    val charged get() = chargedMs > 0 || (pctFrom != null && pctTo != null && pctTo > pctFrom)
    val used: Double? get() = if (charged || pctFrom == null || pctTo == null) null else (pctFrom - pctTo).toDouble().coerceAtLeast(0.0)
    /** %/시간 (충전한 밤이거나 기록이 없으면 null) */
    val rate: Double? get() = used?.let { if (spanMs >= 2 * HOUR) it / (spanMs / HOUR.toDouble()) else null }
}

/** 그 밤에 화면이 꺼진 채 돌던 앱. usual = 다른 밤들의 가운데 값 (비교할 밤이 없으면 null) */
class NightApp(val pkg: String, val ms: Long, val usual: Long?) {
    val unusual get() = usual != null && ms >= HOUR && ms > usual * 3 + 10 * MIN
}

object Nights {
    const val SHORTEST = 3 * HOUR
    private const val GLANCE = 3 * MIN

    /** morning = 그 아침이 든 날의 0시. 전날 21시 ~ 그날 12시 안에서 찾는다 */
    fun find(screen: List<LongArray>, samples: List<Sample>, morning: Long, now: Long): Night? {
        val a = morning - 3 * HOUR; val b = minOf(morning + 12 * HOUR, now)
        if (b - a < SHORTEST) return null
        // 그 밤보다 앞선 화면 기록이 없으면 Android 가 기록을 이미 지웠거나 아직 모으기 전 → 모름
        if (screen.none { it[0] < a }) return null
        val on = screen.filter { it[1] > a && it[0] < b }.map { longArrayOf(maxOf(it[0], a), minOf(it[1], b)) }.sortedBy { it[0] }
        var best: LongArray? = null; var s = a; var wakes = 0
        fun close(e: Long) { if (e - s >= (best?.let { it[1] - it[0] } ?: 0L)) best = longArrayOf(s, e, wakes.toLong()) }
        for (x in on) {
            if (x[1] - x[0] <= GLANCE && x[0] > s && x[1] < b) { wakes++; continue }
            // 잠깐 본 화면이 구간의 맨 끝이면 그 앞에서 끝난 것으로 본다
            close(maxOf(x[0], s)); s = maxOf(s, x[1]); wakes = 0
        }
        close(b)
        val r = best ?: return null
        if (r[1] - r[0] < SHORTEST) return null
        return make(r[0], r[1], r[2].toInt(), samples)
    }

    private fun make(from: Long, to: Long, wakes: Int, all: List<Sample>): Night {
        fun near(t: Long, before: Boolean): Sample? {
            val x = if (before) all.lastOrNull { it.t <= t && t - it.t <= 45 * MIN } ?: all.firstOrNull { it.t in t..(t + 45 * MIN) }
                    else all.firstOrNull { it.t >= t && it.t - t <= 45 * MIN } ?: all.lastOrNull { it.t <= t && t - it.t <= 45 * MIN }
            return x
        }
        val p = near(from, true); val q = near(to, false)
        val mid = all.filter { it.t in from..to }
        var chg = 0L; var full = 0L
        val line = (listOfNotNull(p) + mid + listOfNotNull(q)).distinctBy { it.t }.sortedBy { it.t }
        for (i in 1 until line.size) { val x = line[i - 1]; val y = line[i]
            if (x.chg && y.t > from && x.t < to) { val d = minOf(y.t, to) - maxOf(x.t, from); chg += d; if (x.pct >= 99f) full += d } }
        return Night(from, to, wakes, p?.pct, q?.pct, chg, full, line.maxOfOrNull { it.tempC }, if (p != null && q != null) q.t - p.t else 0L)
    }

    /** 최근 밤들, 최신이 앞 */
    fun recent(screen: List<LongArray>, samples: List<Sample>, now: Long, days: Int = 7): List<Night> {
        val cal = Calendar.getInstance().apply { timeInMillis = now; for (f in intArrayOf(Calendar.HOUR_OF_DAY, Calendar.MINUTE, Calendar.SECOND, Calendar.MILLISECOND)) set(f, 0) }
        val out = ArrayList<Night>()
        repeat(days) { find(screen, samples, cal.timeInMillis, now)?.let { out += it }; cal.add(Calendar.DAY_OF_MONTH, -1) }
        return out
    }

    fun median(v: List<Long>): Long? = if (v.isEmpty()) null else v.sorted().let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }

    /** 다른 밤들의 시간당 소모 가운데 값 (세 밤 이상일 때만 '평소') */
    fun usualRate(n: Night, all: List<Night>): Double? = all.filter { it !== n }.mapNotNull { it.rate }.takeIf { it.size >= 3 }?.sorted()?.let { (it[(it.size - 1) / 2] + it[it.size / 2]) / 2 }

    /** runs = 앱마다 백그라운드(포그라운드 서비스)로 돈 구간들. 이상한 것부터, 그다음 오래 돈 순서 */
    fun apps(n: Night, others: List<Night>, runs: Map<String, List<LongArray>>): List<NightApp> = runs.mapNotNull { (pkg, iv) ->
        val ms = DrainCalc.overlap(n.from, n.to, iv)
        if (ms < 5 * MIN) null else NightApp(pkg, ms, if (others.size < 2) null else median(others.map { o -> DrainCalc.overlap(o.from, o.to, iv) * n.ms / o.ms.coerceAtLeast(1) }))
    }.sortedWith(compareByDescending<NightApp> { it.unusual }.thenByDescending { it.ms })
}

// =================== 바꾸기 전후 ===================
/** kind: 0 앱 업데이트 · 1 앱 설치 · 2 Android 업데이트 · 3 내가 적은 표시 */
class Mark(val t: Long, val name: String, val pkg: String?, val kind: Int)

enum class Turn { UNKNOWN, SAME, BETTER, WORSE }

class Compare(val before: Drain, val after: Drain, val sideMs: Long) {
    val off get() = Changes.judge(before.offRate, after.offRate, before.offH, after.offH, Changes.NEED_OFF_H, 0.3)
    val on get() = Changes.judge(before.onRate, after.onRate, before.onH, after.onH, Changes.NEED_ON_H, 3.0)
}

object Changes {
    const val NEED_OFF_H = 6.0; const val NEED_ON_H = 1.5
    private const val SIDE = 4 * 24 * HOUR

    /** 앞뒤를 같은 길이(최대 4일)로 잘라 비교 */
    fun compare(samples: List<Sample>, screen: List<LongArray>?, t: Long, now: Long): Compare {
        val first = samples.firstOrNull()?.t ?: now
        val side = minOf(SIDE, (now - t).coerceAtLeast(0), (t - first).coerceAtLeast(0))
        val b = samples.filter { it.t in (t - side) until t }; val a = samples.filter { it.t in t..(t + side) }
        return Compare(DrainCalc.analyze(b, screen, 0), DrainCalc.analyze(a, screen, 0), side)
    }

    /** 차이가 작으면(정해 둔 값 · 4분의 1 미만) 비슷한 것으로. 기록이 모자라면 모름 */
    fun judge(b: Double?, a: Double?, bh: Double, ah: Double, need: Double, min: Double): Turn {
        if (b == null || a == null || bh < need || ah < need) return Turn.UNKNOWN
        val d = a - b
        return if (kotlin.math.abs(d) < min || kotlin.math.abs(d) < b * 0.25) Turn.SAME else if (d < 0) Turn.BETTER else Turn.WORSE
    }

    /** 내 표시 저장 형식: 한 줄에 '시각<탭>이름' */
    fun parse(s: String): List<Mark> = s.lines().mapNotNull { l -> val t = l.substringBefore('\t').toLongOrNull() ?: return@mapNotNull null
        val n = l.substringAfter('\t', "").trim(); if (n.isEmpty()) null else if (n.startsWith("\u0001")) Mark(t, n.drop(1), null, 2) else Mark(t, n, null, 3) }.takeLast(30)
    fun format(l: List<Mark>) = l.takeLast(30).joinToString("\n") { "${it.t}\t${if (it.kind == 2) "\u0001" else ""}${clean(it.name)}" }
    fun clean(s: String) = s.filter { it >= ' ' && it != '\u007f' }.trim().take(40)
}

// =================== 충전 버릇 ===================
class Habit(val n: Int, val avgFrom: Int, val avgTo: Int, val toFull: Int, val low: Int, val hot: Int, val fullMs: Long, val night: Int, val tip: Tip)
enum class Tip { HOT, STAYS_FULL, LOW, TO_FULL, GOOD }

object Habits {
    /** 세 번 넘게 충전해야 버릇이라고 부른다 (잠깐 꽂은 5% 미만은 뺌) */
    fun of(all: List<ChargeSession>, hourOf: (Long) -> Int = { Calendar.getInstance().apply { timeInMillis = it }.get(Calendar.HOUR_OF_DAY) }): Habit? {
        val s = all.filter { !it.ongoing && it.gain >= 5f }
        if (s.size < 3) return null
        val full = s.sumOf { it.fullMs }; val hot = s.count { it.maxTemp >= 40f }; val low = s.count { it.from < 15f }; val to = s.count { it.to >= 95f }
        val night = s.count { it.ms >= 3 * HOUR && (hourOf(it.start) >= 21 || hourOf(it.start) < 4) }
        val tip = when {
            hot * 10 >= s.size * 3 -> Tip.HOT
            full / s.size >= 90 * MIN -> Tip.STAYS_FULL
            low * 10 >= s.size * 3 -> Tip.LOW
            to * 10 >= s.size * 6 -> Tip.TO_FULL
            else -> Tip.GOOD
        }
        return Habit(s.size, s.map { it.from }.average().toInt(), s.map { it.to }.average().toInt(), to, low, hot, full, night, tip)
    }
}

// =================== 남은 시간 · 그때까지 버틸까 ===================
/** recent = 방금 3시간의 속도로 셈 (아니면 최근 7일 평균) */
class Left(val hours: Double, val recent: Boolean)

object Lasts {
    fun left(pct: Float, charging: Boolean, samples: List<Sample>, week: Drain?, now: Long): Left? {
        if (charging || pct <= 0f) return null
        val s = samples.filter { it.t >= now - 3 * HOUR }.takeLastWhile { !it.chg }
        if (s.size >= 2) { val dt = s.last().t - s.first().t; val drop = s.first().pct - s.last().pct
            if (dt >= HOUR && drop >= 3f) return Left((pct / (drop / (dt / HOUR.toDouble()))).coerceAtMost(240.0), true) }
        val r = week?.allRate ?: return null
        return if (r < 0.05) null else Left((pct / r).coerceAtMost(240.0), false)
    }

    /** total 시간 뒤의 잔량. 그중 screenH 시간은 화면을 켜고 쓴다고 봄 */
    fun plan(pct: Float, onRate: Double, offRate: Double, total: Double, screenH: Double): Double {
        val on = screenH.coerceIn(0.0, total.coerceAtLeast(0.0))
        return pct - onRate * on - offRate * (total.coerceAtLeast(0.0) - on)
    }
}

// =================== 기록 내보내기 (CSV) ===================
object LogCsv {
    fun of(s: List<Sample>): String {
        val f = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US); val b = StringBuilder("time,level_percent,charging,screen_on,temperature_c,current_ma,charge_mah\r\n")
        for (x in s) b.append(f.format(Date(x.t))).append(',').append(x.pct).append(',').append(if (x.chg) 1 else 0).append(',').append(if (x.screen) 1 else 0)
            .append(',').append(x.tempC).append(',').append(x.ma ?: "").append(',').append(x.mah ?: "").append("\r\n")
        return b.toString()
    }
}

/** 파일 이름으로 쓸 수 있게: 경로 글자 · 보이지 않는 글자 · 앞뒤 점을 빼고 짧게 */
fun fileSafe(s: String): String = s.map { if (it < ' ' || it in "\\/:*?\"<>|" || Character.getType(it) == Character.FORMAT.toInt()) '_' else it }.joinToString("").trim(' ', '.').take(60).ifEmpty { "file" }
