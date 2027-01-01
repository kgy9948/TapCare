package com.namulabs.tasknow

import android.app.ActivityManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorManager
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.StatFs
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.WindowManager
import java.io.File

// ═══════════════ 작업 관리자: 프로세스 (Windows 작업 관리자처럼, 앱별로 묶음) ═══════════════
// 다른 앱의 프로세스는 Android 가 숨기므로 DUMP 권한(정밀 분석)으로 dumpsys 를 읽는다:
//   activity lru = 앱 프로세스와 상태 · cpuinfo = 최근 CPU % · meminfo = 프로세스별 메모리(PSS, 모든 프로세스)

class Proc(val pid: Int, val name: String, val uid: Int, val adj: String, val state: String, var memKb: Long = 0, var cpu: Double = 0.0)

/** 0 = 화면에 보이는 앱 · 1 = 백그라운드 · 2 = 캐시됨 · 3 = 시스템 */
class ProcGroup(val key: String, val label: String, val pkg: String?, val cat: Int, val procs: List<Proc>) {
    val memKb get() = procs.sumOf { it.memKb }
    val cpu get() = procs.sumOf { it.cpu }
}

/** cpuOk = 프로세스별 CPU 를 읽을 수 있음 (Android 17 처럼 cpuinfo 를 앱에서 막은 폰은 false) · memPss = 메모리가 PSS(정확) 인지 RSS(Android 가 가끔 잰 값) 인지 */
class TaskSnap(val groups: List<ProcGroup>, val cpuTotal: Double?, val cpuUser: Double?, val cpuKernel: Double?, val at: Long, val cpuOk: Boolean = true, val memPss: Boolean = true)

object TaskMgr {
    private val lruRx = Regex("^\\s+#\\d+: ([a-z]+)(?:\\+\\s*\\d+)?\\s+([A-Z]+)\\s+\\S+\\s+(\\d+):(\\S+?)/(\\S+)")
    private val cpuRx = Regex("^\\s*([\\d.]+)% (\\d+)/([^:]+):")
    private val totRx = Regex("^\\s*([\\d.]+)% TOTAL: ([\\d.]+)% user \\+ ([\\d.]+)% kernel")
    @Volatile private var memByPid: Map<Int, Pair<String, Long>> = emptyMap()
    @Volatile private var memAt = 0L
    @Volatile private var memPss = true

    /** meminfo 를 못 쓰는 폰: dumpsys activity processes 의 lastRss (Android 가 주기적으로 잰 값, KB) */
    private fun rssFromActivity(): Map<Int, Pair<String, Long>> {
        val out = HashMap<Int, Pair<String, Long>>(); var pid = -1; var name = ""
        val recRx = Regex("^\\s+\\*APP\\* UID \\d+ ProcessRecord\\{\\S+ (\\d+):([^/]+)/")
        val rssRx = Regex("^\\s+lastRss=([\\d.]+)(KB|MB|GB)?")
        Deep.run("activity", "processes", timeoutS = 8) { l ->
            recRx.find(l)?.let { pid = it.groupValues[1].toInt(); name = it.groupValues[2]; return@run }
            if (pid > 0) rssRx.find(l)?.let { m ->
                val v = m.groupValues[1].toDouble()
                val k = when (m.groupValues[2]) { "GB" -> v * 1024 * 1024; "MB" -> v * 1024; "KB" -> v; else -> 0.0 }.toLong()
                if (k > 0) out[pid] = name to k
                pid = -1
            }
        }
        return out
    }

    /** uid 문자열 → 앱 uid (격리 프로세스 u0a445i46 은 그 프로세스를 띄운 앱 u0a445 로) */
    private fun uid(s: String): Int {
        Regex("^u(\\d+)a(\\d+)").find(s)?.let { return it.groupValues[1].toInt() * 100000 + 10000 + it.groupValues[2].toInt() }
        Regex("^u(\\d+)s(\\d+)").find(s)?.let { return it.groupValues[1].toInt() * 100000 + it.groupValues[2].toInt() }
        return s.toIntOrNull() ?: -1
    }

    fun lru(): List<Proc> {
        val out = ArrayList<Proc>()
        Deep.run("activity", "lru", timeoutS = 8) { l -> lruRx.find(l)?.let { m ->
            out += Proc(m.groupValues[3].toInt(), m.groupValues[4], uid(m.groupValues[5]), m.groupValues[1], m.groupValues[2]) } }
        return out
    }

    /** meminfo 는 몇 초 걸리므로 20초에 한 번만 */
    fun refreshMem(force: Boolean = false) {
        if (!force && SystemClock.elapsedRealtime() - memAt < 20_000 && memByPid.isNotEmpty()) return
        val pss = ProcStats.memByProcess().associate { it.third to (it.first to it.second) }
        memPss = pss.isNotEmpty()
        memByPid = if (memPss) pss else rssFromActivity()
        memAt = SystemClock.elapsedRealtime()
    }

    fun snapshot(c: Context, withMem: Boolean): TaskSnap {
        if (withMem) refreshMem()
        val procs = lru()
        val cpu = HashMap<Int, Double>(); var tot: Double? = null; var u: Double? = null; var k: Double? = null
        val cpuOk = Deep.run("cpuinfo", timeoutS = 6) { l ->
            totRx.find(l)?.let { tot = it.groupValues[1].toDouble(); u = it.groupValues[2].toDouble(); k = it.groupValues[3].toDouble(); return@run }
            cpuRx.find(l)?.let { cpu[it.groupValues[2].toInt()] = it.groupValues[1].toDouble() } }
        val mem = memByPid
        for (p in procs) { p.cpu = cpu[p.pid] ?: 0.0; p.memKb = mem[p.pid]?.second ?: 0 }
        val pm = c.packageManager
        val byUid = procs.groupBy { it.uid }
        val groups = ArrayList<ProcGroup>()
        for ((u0, list) in byUid) {
            val pkgs = if (u0 >= 10000) runCatching { pm.getPackagesForUid(u0)?.toList() }.getOrNull().orEmpty() else emptyList()
            // 대표 패키지: 프로세스 이름(':' 앞)과 같은 것, 아니면 첫 번째
            val pkg = pkgs.firstOrNull { pk -> list.any { it.name.substringBefore(':') == pk } } ?: pkgs.firstOrNull()
            val label = pkg?.let { Apps.label(c, it) } ?: list.first().name
            val best = list.minOf { rank(it.adj) }
            val onScreen = list.any { it.state == "TOP" || it.adj == "fg" || it.adj == "top" }
            val cat = when { u0 in 0 until 10000 -> 3; onScreen -> 0; best <= 4 -> 1; else -> 2 }
            groups += ProcGroup("u$u0", label, pkg, cat, list.sortedByDescending { it.memKb })
        }
        // lru 에 없는 프로세스(system_server · surfaceflinger · 하드웨어 서비스 등) = 시스템 (meminfo 를 읽을 수 있을 때만)
        val seen = procs.map { it.pid }.toHashSet()
        val native = (if (memPss) mem else emptyMap()).filter { it.key !in seen }.map { (pid, v) -> Proc(pid, v.first, 0, "native", "", v.second, cpu[pid] ?: 0.0) }
        for (pr in native) groups += ProcGroup("p${pr.pid}", pr.name.substringAfterLast('/'), null, 3, listOf(pr))
        return TaskSnap(groups, tot, u, k, System.currentTimeMillis(), cpuOk, memPss)
    }

    /** dumpsys 의 adj 종류 → 중요도 (작을수록 중요) */
    fun rank(adj: String) = when (adj) {
        "fg", "top", "pers", "sys" -> 0; "vis", "home" -> 1; "prcp", "prcl", "prcm", "percp" -> 2
        "svc", "svcb", "svcrst", "bkup", "hvy", "prev", "srv" -> 4; else -> 6
    }

    fun stateText(p: Proc) = when (p.adj) {
        "fg", "top" -> tr("화면에 보임", "On screen"); "vis" -> tr("보이는 중", "Visible"); "home" -> tr("홈", "Home"); "pers", "sys" -> tr("시스템 상주", "System, always on")
        "prcp", "prcl", "prcm", "percp" -> tr("알아챌 수 있음 (음악 · 위치 등)", "Noticeable (music, location…)"); "svc", "svcb", "svcrst", "srv" -> tr("백그라운드 서비스", "Background service")
        "bkup" -> tr("백업 중", "Backing up"); "hvy" -> tr("무거운 앱", "Heavy app"); "prev" -> tr("방금 쓴 앱", "Just used"); "cch", "cac", "cache" -> tr("캐시됨", "Cached"); "native" -> tr("네이티브", "Native")
        else -> p.adj
    }

    val CAT get() = listOf(tr("화면에 보이는 앱", "Apps on screen"), tr("백그라운드", "Background"), tr("캐시됨 (언제든 정리 가능)", "Cached (can be cleared any time)"), tr("시스템 프로세스", "System processes"))
}

// ═══════════════ 성능 (실시간) ═══════════════
class CoreNow(val cpu: Int, val curKhz: Long?, val minKhz: Long?, val maxKhz: Long?, val online: Boolean)
class Cluster(val cpus: List<Int>, val minKhz: Long?, val maxKhz: Long?)
class TempNow(val name: String, val type: Int, val celsius: Double)

object Perf {
    private fun rd(p: String): String? = try { File(p).readText().trim().ifEmpty { null } } catch (_: Exception) { null }
    private fun num(p: String) = rd(p)?.toLongOrNull()

    val cores: Int get() = Runtime.getRuntime().availableProcessors().coerceAtLeast(
        rd("/sys/devices/system/cpu/possible")?.substringAfter('-')?.toIntOrNull()?.plus(1) ?: 0)

    fun coresNow(): List<CoreNow> = (0 until cores).map { i ->
        val b = "/sys/devices/system/cpu/cpu$i"
        CoreNow(i, num("$b/cpufreq/scaling_cur_freq"), num("$b/cpufreq/cpuinfo_min_freq"), num("$b/cpufreq/cpuinfo_max_freq"),
            rd("$b/online")?.let { it == "1" } ?: true)
    }

    fun clusters(): List<Cluster> {
        val dir = File("/sys/devices/system/cpu/cpufreq")
        val pol = dir.listFiles { f -> f.name.startsWith("policy") }?.sortedBy { it.name.removePrefix("policy").toIntOrNull() ?: 0 }.orEmpty()
        val out = pol.mapNotNull { f ->
            val cpus = rd("${f.path}/related_cpus")?.split(' ')?.mapNotNull { it.toIntOrNull() } ?: return@mapNotNull null
            Cluster(cpus, num("${f.path}/cpuinfo_min_freq"), num("${f.path}/cpuinfo_max_freq"))
        }
        if (out.isNotEmpty()) return out
        // 정책 폴더를 못 읽으면 최대 클럭이 같은 코어끼리
        return coresNow().groupBy { it.maxKhz }.map { (mx, l) -> Cluster(l.map { it.cpu }, l.first().minKhz, mx) }
    }

    /** GPU 사용률 (%) — 퀄컴 Adreno · 일부 Mali 만 */
    fun gpuBusy(): Int? = rd("/sys/class/kgsl/kgsl-3d0/gpu_busy_percentage")?.filter { it.isDigit() }?.toIntOrNull()
        ?: rd("/sys/kernel/gpu/gpu_busy")?.filter { it.isDigit() }?.toIntOrNull()
    fun gpuMaxHz(): Long? = num("/sys/class/kgsl/kgsl-3d0/max_gpuclk") ?: num("/sys/kernel/gpu/gpu_max_clock")?.times(1_000_000)

    /** 온도: DUMP 가 있으면 thermalservice 의 센서 전부 */
    fun temps(): List<TempNow> {
        val out = ArrayList<TempNow>(); var on = false
        val rx = Regex("Temperature\\{mValue=([-\\d.]+), mType=(\\d+), mName=([^,]+),")
        Deep.run("thermalservice", timeoutS = 5) { l ->
            if (l.startsWith("Current temperatures from HAL")) { on = true; return@run }
            if (on && !l.startsWith("\t") && !l.startsWith(" ")) on = false
            if (on) rx.find(l)?.let { m -> val v = m.groupValues[1].toDouble(); if (v > -40 && v != 0.0) out += TempNow(m.groupValues[3], m.groupValues[2].toInt(), v) }
        }
        return out
    }
    fun tempKind(t: Int) = when (t) { 0 -> "CPU"; 1 -> "GPU"; 2 -> tr("배터리", "Battery"); 3 -> tr("표면", "Surface"); 4 -> tr("USB 포트", "USB port"); 5 -> tr("통신 칩", "Modem"); 6 -> "BCL"; 9 -> "NPU"; else -> tr("센서", "Sensor") }

    fun thermal(c: Context): Pair<Int, Float?> {
        val pm = c.getSystemService(PowerManager::class.java)
        val st = if (Build.VERSION.SDK_INT >= 29) pm.currentThermalStatus else -1
        val hr = if (Build.VERSION.SDK_INT >= 30) runCatching { pm.getThermalHeadroom(10) }.getOrNull()?.takeIf { !it.isNaN() } else null
        return st to hr
    }
    fun thermalText(s: Int) = when (s) { 0 -> tr("정상", "normal"); 1 -> tr("조금 따뜻함", "Slightly warm"); 2 -> tr("따뜻함 (성능 약간 제한)", "Warm (speed slightly limited)"); 3 -> tr("뜨거움 (성능 제한)", "Hot (speed limited)"); 4 -> tr("매우 뜨거움", "Very hot"); 5 -> tr("위험", "Critical"); 6 -> tr("곧 꺼짐", "About to shut down"); else -> tr("알 수 없음", "Unknown") }
}

// ═══════════════ 기기 정보 (CPU-Z 처럼) ═══════════════
class GpuInfo(val renderer: String, val vendor: String, val version: String, val exts: Int)

object DeviceInfo {
    private val SOC = mapOf(
        "SM8750" to "Snapdragon 8 Elite", "SM8650" to "Snapdragon 8 Gen 3", "SM8550" to "Snapdragon 8 Gen 2", "SM8475" to "Snapdragon 8+ Gen 1",
        "SM8450" to "Snapdragon 8 Gen 1", "SM8350" to "Snapdragon 888", "SM8250" to "Snapdragon 865", "SM8150" to "Snapdragon 855",
        "SM7675" to "Snapdragon 7+ Gen 3", "SM7550" to "Snapdragon 7 Gen 3", "SM7475" to "Snapdragon 7+ Gen 2", "SM7450" to "Snapdragon 7 Gen 1",
        "SM6450" to "Snapdragon 6 Gen 1", "SM6375" to "Snapdragon 695", "s5e9945" to "Exynos 2400", "s5e9925" to "Exynos 2200",
        "s5e8845" to "Exynos 1480", "s5e8835" to "Exynos 1380", "s5e8825" to "Exynos 1280", "Tensor G4" to "Google Tensor G4",
        "MT6989" to "Dimensity 9300", "MT6985" to "Dimensity 9200", "MT6897" to "Dimensity 8300", "MT6886" to "Dimensity 7200")

    fun socModel(): String = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else Build.HARDWARE
    fun socName(): String { val m = socModel(); return SOC[m] ?: SOC.entries.firstOrNull { m.contains(it.key, true) }?.value ?: m }
    fun socMaker(): String = if (Build.VERSION.SDK_INT >= 31) Build.SOC_MANUFACTURER else "-"

    @Volatile private var gpu: GpuInfo? = null
    /** 보이지 않는 1x1 OpenGL 화면을 잠깐 만들어 GPU 이름을 읽는다 */
    fun gpu(): GpuInfo? {
        gpu?.let { return it }
        return try {
            val d = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY); val v = IntArray(2); EGL14.eglInitialize(d, v, 0, v, 1)
            val cfg = arrayOfNulls<EGLConfig>(1); val n = IntArray(1)
            EGL14.eglChooseConfig(d, intArrayOf(EGL14.EGL_RENDERABLE_TYPE, 4, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE), 0, cfg, 0, 1, n, 0)
            val ctx = EGL14.eglCreateContext(d, cfg[0], EGL14.EGL_NO_CONTEXT, intArrayOf(0x3098, 2, EGL14.EGL_NONE), 0)
            val sf = EGL14.eglCreatePbufferSurface(d, cfg[0], intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
            EGL14.eglMakeCurrent(d, sf, sf, ctx)
            val g = GpuInfo(GLES20.glGetString(GLES20.GL_RENDERER) ?: "-", GLES20.glGetString(GLES20.GL_VENDOR) ?: "-",
                GLES20.glGetString(GLES20.GL_VERSION) ?: "-", (GLES20.glGetString(GLES20.GL_EXTENSIONS) ?: "").split(' ').count { it.isNotBlank() })
            EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(d, sf); EGL14.eglDestroyContext(d, ctx); EGL14.eglTerminate(d)
            g.also { gpu = it }
        } catch (_: Exception) { null }
    }

    fun display(c: Context): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val wm = c.getSystemService(WindowManager::class.java)
        @Suppress("DEPRECATION") val d = wm.defaultDisplay
        val mode = d.mode
        out += tr("해상도 (최대)", "Resolution (max)") to "${mode.physicalWidth} × ${mode.physicalHeight}"
        val dm = c.resources.displayMetrics
        out += tr("지금 해상도", "Resolution now") to "${dm.widthPixels} × ${dm.heightPixels + 0}"
        out += tr("밀도", "Density") to "${dm.densityDpi} dpi (${densityName(dm.densityDpi)})"
        val inch = Math.hypot(mode.physicalWidth / dm.xdpi.toDouble(), mode.physicalHeight / dm.ydpi.toDouble())
        out += tr("크기 (추정)", "Size (estimate)") to String.format(tr("%.1f 인치", "%.1f inch"), inch)
        out += tr("주사율", "Refresh rate") to tr("지금 ${d.refreshRate.toInt()} Hz · 지원 ", "Now ${d.refreshRate.toInt()} Hz · supports ") + d.supportedModes.map { it.refreshRate.toInt() }.distinct().sorted().joinToString(" / ") + " Hz"
        val hdr = d.hdrCapabilities?.supportedHdrTypes?.map { when (it) { 1 -> "Dolby Vision"; 2 -> "HDR10"; 3 -> "HLG"; 4 -> "HDR10+"; else -> "HDR" } }.orEmpty()
        out += "HDR" to (hdr.distinct().joinToString(" · ").ifEmpty { tr("없음", "None") })
        if (Build.VERSION.SDK_INT >= 26) out += tr("넓은 색 영역", "Wide colour") to (if (d.isWideColorGamut) tr("지원", "Supported") else tr("없음", "None"))
        return out
    }
    private fun densityName(d: Int) = when { d >= 640 -> "xxxhdpi"; d >= 480 -> "xxhdpi"; d >= 320 -> "xhdpi"; d >= 240 -> "hdpi"; else -> "mdpi" }

    fun system(c: Context): List<Pair<String, String>> {
        val am = c.getSystemService(ActivityManager::class.java); val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
        val st = StatFs(Environment.getDataDirectory().path)
        val up = SystemClock.elapsedRealtime()
        return listOf(
            tr("모델", "Model") to "${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})",
            "Android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            tr("보안 패치", "Security patch") to (Build.VERSION.SECURITY_PATCH ?: "-"),
            tr("빌드", "Build") to Build.DISPLAY,
            tr("커널", "Kernel") to (System.getProperty("os.version") ?: "-"),
            "Java VM" to "${System.getProperty("java.vm.name")} ${System.getProperty("java.vm.version")}",
            tr("명령어 세트 (ABI)", "Instruction sets (ABI)") to Build.SUPPORTED_ABIS.joinToString(", "),
            "RAM" to fmtBytes(mi.totalMem),
            tr("저장 공간", "Storage") to tr("${fmtBytes(st.totalBytes)} (남음 ${fmtBytes(st.availableBytes)})", "${fmtBytes(st.totalBytes)} (${fmtBytes(st.availableBytes)} free)"),
            tr("부트로더", "Bootloader") to Build.BOOTLOADER,
            tr("베이스밴드", "Baseband") to (Build.getRadioVersion() ?: "-"),
            tr("켜진 지", "Up for") to fmtDur(up),
        )
    }

    fun sensors(c: Context): List<Sensor> = c.getSystemService(SensorManager::class.java).getSensorList(Sensor.TYPE_ALL)

    fun features(c: Context): List<String> {
        val pm = c.packageManager
        val f = listOf(PackageManager.FEATURE_NFC to "NFC", PackageManager.FEATURE_BLUETOOTH_LE to tr("블루투스 LE", "Bluetooth LE"), PackageManager.FEATURE_WIFI_DIRECT to "Wi-Fi Direct",
            PackageManager.FEATURE_FINGERPRINT to tr("지문", "Fingerprint"), PackageManager.FEATURE_VULKAN_HARDWARE_VERSION to "Vulkan", "android.hardware.uwb" to "UWB",
            PackageManager.FEATURE_CAMERA_AR to tr("AR 카메라", "AR camera"), "android.software.vulkan.deqp.level" to "Vulkan dEQP", PackageManager.FEATURE_TELEPHONY_EUICC to "eSIM")
        return f.filter { pm.hasSystemFeature(it.first) }.map { it.second }
    }
}
