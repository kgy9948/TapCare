package com.namulabs.tasknow

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * 정밀 분석: PC 에서 adb 로 DUMP · PACKAGE_USAGE_STATS 권한을 한 번 주면 (ADB_GRANT)
 * 폰 안에서 dumpsys 를 직접 읽는다 — Android 배터리 통계(앱별 mAh · 깨우기) · 삼성 기기 관리(일별 기록 · 이상 앱) · 메모리 · CPU.
 */
object Deep {
    /** 마지막으로 Android 가 거부한 이유 (Permission Denial …) — 권한 안내에 씀 */
    @Volatile var denied: String? = null

    /** dumpsys 실행 후 줄 단위로 넘긴다 (출력이 수 MB 라 저장하지 않음) */
    fun run(vararg args: String, timeoutS: Long = 25, each: (String) -> Unit): Boolean = try {
        val p = ProcessBuilder(listOf("dumpsys") + args).redirectErrorStream(true).start()
        val r = BufferedReader(InputStreamReader(p.inputStream), 1 shl 16); var n = 0; var first = ""
        // 아무 글도 안 나오고 멈춘 dumpsys 도 제때 끝낸다 (readLine 은 스스로 깨어나지 못함)
        val dog = Thread({ try { if (!p.waitFor(timeoutS, TimeUnit.SECONDS)) p.destroyForcibly() } catch (_: InterruptedException) {} }, "dumpsys-limit").apply { isDaemon = true; start() }
        try { while (true) { val l = r.readLine() ?: break; if (n == 0) first = l; each(l); n++ } } catch (_: java.io.IOException) {}
        if (!p.waitFor(2, TimeUnit.SECONDS)) p.destroyForcibly()
        dog.interrupt()
        if (first.startsWith("Permission Denial")) denied = first else if (n > 5) denied = null
        n > 5
    } catch (e: Exception) { android.util.Log.w("TapCare", "dumpsys ${args.joinToString(" ")} failed: $e"); false }

    fun durMs(s: String): Long {
        var t = 0L
        Regex("(\\d+)(ms|d|h|m|s)").findAll(s).forEach { m ->
            val v = m.groupValues[1].toLong()
            t += when (m.groupValues[2]) { "d" -> v * 86_400_000; "h" -> v * 3_600_000; "m" -> v * 60_000; "s" -> v * 1000; else -> v }
        }
        return t
    }

    fun uidOf(s: String): Int? {
        Regex("u(\\d+)a(\\d+)").matchEntire(s)?.let { return it.groupValues[1].toInt() * 100000 + 10000 + it.groupValues[2].toInt() }
        Regex("u(\\d+)s(\\d+)").matchEntire(s)?.let { return it.groupValues[1].toInt() * 100000 + it.groupValues[2].toInt() }
        return s.toIntOrNull()
    }
}

// ---------- batterystats (마지막 충전 이후) ----------
class BsUid(val uid: Int, val mah: Double, val fgMs: Long, val bgMs: Long, val fgsMs: Long)
class BsWake(val who: String, val uid: Int?, val ms: Long, val times: Int)
class BsResult(
    val onBatteryMs: Long, val screenOffMs: Long, val capacity: Int?, val dischargeMah: Double?, val offMah: Double?, val onMah: Double?,
    val screenOnMs: Long, val btScanMs: Long, val partialMs: Long, val global: List<Pair<String, Double>>, val uids: List<BsUid>,
    val partial: List<BsWake>, val kernel: List<BsWake>,
)

object BatteryStats {
    private val GLOBAL_KO get() = mapOf("screen" to tr("화면", "Screen"), "cpu" to "CPU", "bluetooth" to tr("블루투스", "Bluetooth"), "camera" to tr("카메라", "Camera"), "audio" to tr("오디오", "Audio"),
        "video" to tr("동영상", "Video"), "flashlight" to tr("손전등", "Flashlight"), "mobile_radio" to tr("모바일 네트워크", "Mobile network"), "sensors" to tr("센서", "Sensor"), "wifi" to "Wi-Fi",
        "wakelock" to tr("깨우기(wakelock)", "Wakelocks"), "ambient_display" to tr("AOD · 상시 표시", "Always-on display"), "gnss" to "GPS", "idle" to tr("대기", "Idle"), "memory" to tr("메모리", "Memory"),
        "phone" to tr("통화", "Calls"), "system_services" to tr("시스템 서비스", "System services"), "cell" to tr("셀 대기", "Cell standby"), "custom" to tr("기타", "Other"))
    fun ko(k: String) = GLOBAL_KO[k.lowercase()] ?: k

    fun read(): BsResult? {
        var inStats = false; var sec = ""; var est = false; var estGlobal = false
        var onBat = 0L; var off = 0L; var cap: Int? = null; var dis: Double? = null; var offD: Double? = null; var onD: Double? = null
        var scrOn = 0L; var bt = 0L; var part = 0L
        val global = ArrayList<Pair<String, Double>>(); val uids = ArrayList<BsUid>()
        val partial = ArrayList<BsWake>(); val kernel = ArrayList<BsWake>()
        val uidRx = Regex("^\\s+(?:UID|Uid) (\\S+): ([\\d.]+)(.*)")
        val glRx = Regex("^\\s{4,6}([a-z_]+): ([\\d.]+)(?: apps|\\s|$)")
        val pRx = Regex("^\\s+Wake lock (\\S+) (.+?): ((?:\\d+(?:ms|d|h|m|s) ?)+)\\((\\d+) times\\)")
        val kRx = Regex("^\\s+Kernel Wake lock (.+?): ((?:\\d+(?:ms|d|h|m|s) ?)+)\\((\\d+) times\\)")
        val ok = Deep.run("batterystats") { l ->
            if (l.startsWith("Statistics since last charge")) { inStats = true; return@run }
            if (!inStats) return@run
            if (l.isNotEmpty() && !l[0].isWhitespace()) { inStats = false; return@run }
            val t = l.trim()
            when {
                t.startsWith("Estimated battery capacity:") -> cap = t.substringAfter(':').trim().substringBefore(' ').toDoubleOrNull()?.toInt()
                t.startsWith("Time on battery:") -> onBat = Deep.durMs(t.substringAfter(':').substringBefore('('))
                t.startsWith("Time on battery screen off:") -> off = Deep.durMs(t.substringAfter(':').substringBefore('('))
                t.startsWith("Discharge:") -> dis = t.substringAfter(':').trim().substringBefore(' ').toDoubleOrNull()
                t.startsWith("Screen off discharge:") -> offD = t.substringAfter(':').trim().substringBefore(' ').toDoubleOrNull()
                t.startsWith("Screen on discharge:") -> onD = t.substringAfter(':').trim().substringBefore(' ').toDoubleOrNull()
                t.startsWith("Screen on:") -> scrOn = Deep.durMs(t.substringAfter(':').substringBefore('('))
                t.startsWith("Bluetooth scan time:") -> bt = Deep.durMs(t.substringAfter(':'))
                t.startsWith("Total partial wakelock time:") -> part = Deep.durMs(t.substringAfter(':'))
                t.startsWith("Estimated power use") -> { est = true; estGlobal = true; sec = "est" }
                t.startsWith("All kernel wake locks") -> { sec = "kernel"; est = false }
                t.startsWith("All partial wake locks") -> { sec = "partial"; est = false }
                t.startsWith("All wakeup reasons") || t.startsWith("CPU freqs") -> sec = ""
            }
            if (est) {
                if (t.startsWith("(")) estGlobal = false   // (on battery, screen on) 같은 세부 줄
                uidRx.find(l)?.let { m ->
                    estGlobal = false
                    val rest = m.groupValues[3]
                    fun part(k: String) = Regex("\\b$k: [\\d.]+ \\(([^)]*)\\)").find(rest)?.groupValues?.get(1)?.let(Deep::durMs) ?: 0L
                    Deep.uidOf(m.groupValues[1])?.let { uids += BsUid(it, m.groupValues[2].toDouble(), part("fg"), part("bg"), part("fgs")) }
                    return@run
                }
                if (estGlobal) glRx.find(l)?.let { m -> if (global.none { it.first == m.groupValues[1] }) global += m.groupValues[1] to m.groupValues[2].toDouble() }
                // 구형(Android 11 이하): "Screen: 123" "Cell standby: 12"
                if (estGlobal) Regex("^\\s+([A-Z][A-Za-z ]+): ([\\d.]+)").find(l)?.let { m ->
                    val k = m.groupValues[1]; if (k != "Capacity") global += k.lowercase().replace(' ', '_') to m.groupValues[2].toDouble() }
            }
            if (sec == "partial") pRx.find(l)?.let { m ->
                if (partial.size < 400) partial += BsWake(m.groupValues[2], Deep.uidOf(m.groupValues[1]), Deep.durMs(m.groupValues[3]), m.groupValues[4].toInt()) }
            if (sec == "kernel") kRx.find(l)?.let { m ->
                if (kernel.size < 200) kernel += BsWake(m.groupValues[1], null, Deep.durMs(m.groupValues[2]), m.groupValues[3].toInt()) }
        }
        if (!ok || (onBat == 0L && uids.isEmpty())) return null
        return BsResult(onBat, off, cap, dis, offD, onD, scrOn, bt, part, global.sortedByDescending { it.second },
            uids.sortedByDescending { it.mah }, partial.sortedByDescending { it.ms }.take(15), kernel.sortedByDescending { it.ms }.take(10))
    }
}

// ---------- 삼성 기기 관리 (sdhms): 일별 소모 · 기간별 앱 소모 · 이상 앱 ----------
class SamDay(val start: String, val end: String, val mah: Double, val pct: Int, val onMs: Long, val offMs: Long, val onPct: Double, val offPct: Double)
class SamApp(val uid: Int, val mah: Double, val fg: String, val bg: String, val pkg: String)
class SamPeriod(val title: String, val onBat: String, val off: String, val totalPct: String, val offPct: String, val apps: List<SamApp>)
class SamAnomaly(val kind: String, val time: String, val pkg: String)
class SamResult(val days: List<SamDay>, val periods: List<SamPeriod>, val anomalies: List<SamAnomaly>, val health: Int?, val firstUse: String?, val cycles: Int?)

object Samsung {
    private val KIND get() = mapOf("EXCESSIVE_BLUETOOTH_SCAN" to tr("블루투스 검색 과다", "Too much Bluetooth scanning"), "EXCESSIVE_CPU_KILL" to tr("CPU 과다 사용", "Too much CPU"),
        "AAPP" to tr("비정상 동작", "Abnormal behaviour"), "EXCESSIVE_WAKEUPS_IN_BACKGROUND" to tr("백그라운드 깨우기 과다", "Too many background wake-ups"), "EXCESSIVE_APP_CRASH_ANR" to tr("잦은 오류 · 응답 없음", "Frequent crashes · not responding"),
        "EXCESSIVE_WAKELOCK" to tr("깨우기 과다", "Too many wakelocks"), "EXCESSIVE_MOBILE_NETWORK_IN_BACKGROUND" to tr("백그라운드 모바일 데이터 과다", "Too much background mobile data"),
        "EXCESSIVE_UID_CPU_USAGE" to tr("CPU 과다 사용", "Too much CPU"), "EXCESSIVE_GPS" to tr("GPS 과다", "Too much GPS"))

    fun read(): SamResult? {
        val days = LinkedHashMap<String, SamDay>(); val periods = ArrayList<SamPeriod>(); val an = ArrayList<SamAnomaly>()
        var sec = ""; var kind = ""; var cur: MutableMap<String, String>? = null; var curApps: MutableList<SamApp>? = null
        val dayRx = Regex("^\\s+(\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d)\\S* \\|\\s+(\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d)\\S* \\|\\s+([\\d.]+) \\|\\s+(\\d+) \\|\\s+(.*?) \\|\\s+(.*?) \\|\\s+([\\d.]+)\\([\\d.]+\\) \\|\\s+([\\d.]+)\\(")
        val appRx = Regex("^\\s+(-?\\d+) \\|\\s+([\\d.]+) \\|\\s+(.*?) \\|\\s+(.*?) \\|\\s+(\\S+)")
        val bartRx = Regex("-DT (\\S+ \\S+)-UID\\s+(\\d+)-.*-PKG (\\S+)")
        val dcRx = Regex("^\\s+(\\d{4}-\\d\\d-\\d\\d \\d\\d:\\d\\d)\\S* \\|\\s+(\\d+) \\|\\s+(\\S+) \\|\\s+(\\d+) \\|\\s+(\\S+)")
        var health: Int? = null
        fun flush() { val c = cur; val a = curApps; if (c != null && a != null) periods += SamPeriod(c["title"] ?: "", c["bat"] ?: "", c["off"] ?: "", c["total"] ?: "", c["offp"] ?: "", a.toList()); cur = null; curApps = null }
        val ok = Deep.run("sdhms") { l ->
            val t = l.trim()
            when {
                t == "Daily batterystats" || t.startsWith("History batterystats") -> { sec = "daily"; return@run }
                t.startsWith("Anomaly List For DeviceCare") -> { sec = "dc"; return@run }
                t == "[Batterystats Collector]" -> { sec = "coll"; return@run }
                t == "[Bartender List]" -> { sec = "bart"; return@run }
                t.startsWith("Daily Summary") || t.startsWith("SDHMS RUT") -> { flush(); sec = ""; return@run }
                t.startsWith("[") && sec == "bart" -> { sec = ""; return@run }
                t.startsWith("[") && sec == "coll" -> { flush(); sec = ""; return@run }
            }
            when (sec) {
                "daily" -> dayRx.find(l)?.let { m ->
                    val k = m.groupValues[1].take(10)
                    days[k] = SamDay(m.groupValues[1], m.groupValues[2], m.groupValues[3].toDouble(), m.groupValues[4].toInt(),
                        Deep.durMs(m.groupValues[5]), Deep.durMs(m.groupValues[6]), m.groupValues[7].toDouble(), m.groupValues[8].toDouble()) }
                "dc" -> dcRx.find(l)?.let { m -> an += SamAnomaly(if (m.groupValues[5] == "deepSleep") tr("자동 '깊은 절전'", "Put into deep sleep automatically") else tr("이상 감지", "Anomaly found"), m.groupValues[1], m.groupValues[3]) }
                "bart" -> {
                    if (t.isNotEmpty() && !t.contains("-DT ") && t.all { it.isUpperCase() || it == '_' }) kind = t
                    bartRx.find(t)?.let { m -> an += SamAnomaly(KIND[kind] ?: kind, m.groupValues[1].replace('/', '-'), m.groupValues[3]) }
                }
                "coll" -> {
                    if (t.startsWith("Stats from") || t.startsWith("Stats since")) { flush(); cur = mutableMapOf("title" to t); curApps = mutableListOf() }
                    else if (t.startsWith("Time on battery screen off:")) cur?.put("off", t.substringAfter(':').trim())
                    else if (t.startsWith("Time on battery:")) cur?.put("bat", t.substringAfter(':').trim())
                    else if (t.startsWith("Battery use(%) total:")) cur?.put("total", t.substringAfter(':').trim())
                    else if (t.startsWith("Battery use(%) while screen off:")) cur?.put("offp", t.substringAfter(':').trim())
                    else appRx.find(l)?.let { m -> m.groupValues[1].toIntOrNull()?.let { uid ->
                        curApps?.add(SamApp(uid, m.groupValues[2].toDoubleOrNull() ?: 0.0, m.groupValues[3].trim(), m.groupValues[4].trim(), m.groupValues[5])) } }
                }
            }
        }
        flush()
        // 배터리 수명 · 첫 사용일 · 누적 방전(%) → 충전 횟수 (삼성 dumpsys battery)
        var first: String? = null; var cyc: Int? = null
        Deep.run("battery", timeoutS = 8) { l -> val t = l.trim(); val v = Regex("(\\d+)").find(t.substringAfter(':'))?.groupValues?.get(1)
            when {
                t.startsWith("mSavedBatteryBsoh") -> health = v?.toIntOrNull()
                t.startsWith("battery FirstUseDate") -> first = v?.takeIf { it.length == 8 }?.let { "${it.take(4)}-${it.substring(4, 6)}-${it.takeLast(2)}" }
                t.startsWith("mSavedBatteryUsage") -> cyc = v?.toIntOrNull()?.let { it / 100 }
            } }
        if (!ok || (days.isEmpty() && periods.isEmpty())) return null
        val now = System.currentTimeMillis(); val cut = fmtDate(now - 120L * 86_400_000)
        return SamResult(days.values.sortedByDescending { it.start }.take(30), periods,
            an.filter { it.time.take(10) >= cut }.sortedByDescending { it.time }, health, first, cyc)
    }
}

// ---------- 메모리 · CPU (프로세스별) ----------
object ProcStats {
    /** dumpsys meminfo: 프로세스별 PSS/RSS (KB) */
    fun memByProcess(): List<Triple<String, Long, Int>> {
        val out = ArrayList<Triple<String, Long, Int>>(); var on = false; var done = false
        val rx = Regex("^\\s*([\\d,]+)K: (\\S+) \\(pid (\\d+)")
        Deep.run("meminfo", timeoutS = 20) { l ->
            if (done) return@run
            if (l.startsWith("Total PSS by process") || l.startsWith("Total RSS by process")) { on = true; return@run }
            if (on) { val m = rx.find(l); if (m != null) out += Triple(m.groupValues[2], m.groupValues[1].replace(",", "").toLong(), m.groupValues[3].toInt())
                      else if (l.isBlank() || l.startsWith("Total")) { if (out.isNotEmpty()) done = true } }
        }
        return out.sortedByDescending { it.second }
    }
    /** dumpsys cpuinfo: 최근 CPU 사용률 (%) */
    fun cpu(): List<Pair<String, Double>> {
        val out = ArrayList<Pair<String, Double>>(); val rx = Regex("^\\s*([\\d.]+)% \\d+/([^:]+):")
        Deep.run("cpuinfo", timeoutS = 10) { l -> rx.find(l)?.let { out += it.groupValues[2] to it.groupValues[1].toDouble() } }
        return out.sortedByDescending { it.second }
    }
}
