package com.namulabs.tasknow

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.storage.StorageManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** 화면들이 함께 쓰는 상태 + 불러오기 (무거운 일은 백그라운드) */
object Hub {
    /** 백그라운드 작업이 실패해도 앱이 꺼지지 않게: 기록만 남기고 계속 (마지막 오류는 설정 › 정보에서 볼 수 있게 보관) */
    var lastError by mutableStateOf<String?>(null)
    private val onError = kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
        android.util.Log.e("TaskNow", "background job failed", e)
        lastError = e.toString().take(300)
    }
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + onError)
    var tick by mutableIntStateOf(0)

    var bat by mutableStateOf<BatNow?>(null)
    var samples by mutableStateOf<List<Sample>>(emptyList())
    var drain by mutableStateOf<Drain?>(null)
    var charges by mutableStateOf<List<ChargeSession>>(emptyList())
    var daily by mutableStateOf<List<DayStat>>(emptyList())

    var win by mutableIntStateOf(0)                 // 0 = 24시간 · 1 = 3일 · 2 = 7일
    val winMs get() = longArrayOf(86_400_000L, 3 * 86_400_000L, 7 * 86_400_000L)[win]
    var usage by mutableStateOf<UsageResult?>(null)
    var suspects by mutableStateOf<List<Suspect>>(emptyList())
    var usageBusy by mutableStateOf(false)

    var apps by mutableStateOf<List<AppItem>?>(null)
    var flags by mutableStateOf<Flags?>(null)
    var appsProg by mutableFloatStateOf(-1f)

    var storeTotal by mutableStateOf(0L); var storeFree by mutableStateOf(0L)
    var scan by mutableStateOf<ScanResult?>(null)
    var scanCount by mutableIntStateOf(-1)
    var dupes by mutableStateOf<List<List<FEntry>>?>(null)
    var dupProg by mutableFloatStateOf(-1f)
    val gone = mutableStateMapOf<String, Boolean>()   // 이번에 지운 파일 (목록에서 숨김)
    var trash by mutableStateOf<List<TrashItem>>(emptyList())

    var bs by mutableStateOf<BsResult?>(null)
    var sam by mutableStateOf<SamResult?>(null)
    var deepBusy by mutableStateOf(false)
    var deepTried by mutableStateOf(false)
    var procMem by mutableStateOf<List<Triple<String, Long, Int>>?>(null)
    var procCpu by mutableStateOf<List<Pair<String, Double>>?>(null)

    var checks by mutableStateOf<List<Check>?>(null)

    class Measured(val name: String, val pkg: String?, val mah: Double, val sub: String?)
    var measuredTitle = ""
    /** 정밀 분석 결과에서 앱별 실측 mAh: 배터리 사용 2시간 이상인 '완충 이후'가 있으면 그것, 없으면 삼성 최근 기간 */
    fun measured(): List<Measured> {
        val c = ctx ?: return emptyList()
        val b = bs
        if (b != null && b.onBatteryMs >= 2 * 3_600_000L && b.uids.isNotEmpty()) {
            measuredTitle = "마지막 완충 이후 ${fmtDur(b.onBatteryMs)}"
            return b.uids.filter { it.mah >= 1 }.map { u -> val (n, pk) = Apps.uidName(c, u.uid)
                Measured(n, pk, u.mah, listOfNotNull(u.fgMs.takeIf { it > 0 }?.let { "화면 ${fmtDur(it)}" }, u.bgMs.takeIf { it > 0 }?.let { "백그라운드 ${fmtDur(it)}" }).joinToString(" · ").ifEmpty { null }) }
        }
        val per = sam?.periods?.filter { it.apps.isNotEmpty() && it.title.startsWith("Stats from") }?.maxByOrNull { it.totalPct.toDoubleOrNull() ?: 0.0 } ?: return emptyList()
        measuredTitle = per.title.removePrefix("Stats from").replace(" to ", " ~ ").trim()
        return per.apps.map { a -> val (n, pk) = Apps.uidName(c, a.uid)
            Measured(n, pk, a.mah, listOfNotNull(a.fg.takeIf { it.isNotBlank() }?.let { "화면 $it" }, a.bg.takeIf { it.isNotBlank() }?.let { "백그라운드 $it" }).joinToString(" · ").ifEmpty { null }) }
            .sortedByDescending { it.mah }
    }
    var ctx: Context? = null

    fun refreshBattery(c: Context) = scope.launch {
        Samples.record(c)
        bat = Bat.read(c); val s = Samples.load(c); samples = s
        val now = System.currentTimeMillis()
        val scr = if (Access.usage(c)) try { Usage.collect(c, now - 14 * 86_400_000L, now).screenOn } catch (_: Exception) { null } else null
        drain = DrainCalc.analyze(s, scr, now - 7 * 86_400_000L)
        charges = try { Charges.sessions(s) } catch (_: Exception) { emptyList() }
        daily = try { Daily.compute(s, scr, now) } catch (_: Exception) { emptyList() }
        Widget.update(c)
    }

    fun loadUsage(c: Context) {
        if (usageBusy || !Access.usage(c)) return
        usageBusy = true
        scope.launch {
            try {
                val now = System.currentTimeMillis(); val u = Usage.collect(c, now - winMs, now)
                val fl = flags ?: Apps.flags(c, c.packageManager.getInstalledApplications(0).map { it.packageName }).also { flags = it }
                usage = u; suspects = Suspects.rank(c, u, fl)
            } catch (_: Exception) {}
            usageBusy = false
        }
    }

    fun loadApps(c: Context, force: Boolean = false) {
        if (appsProg >= 0f || (apps != null && !force)) return
        appsProg = 0f
        scope.launch {
            try { val (l, f) = Apps.load(c) { appsProg = it }; apps = l; flags = f } catch (_: Exception) {}
            appsProg = -1f
        }
    }

    fun loadStorage(c: Context) = scope.launch {
        try {
            val ssm = c.getSystemService(StorageStatsManager::class.java)
            storeTotal = ssm.getTotalBytes(StorageManager.UUID_DEFAULT); storeFree = ssm.getFreeBytes(StorageManager.UUID_DEFAULT)
        } catch (_: Exception) {
            val f = Scanner.ROOT; storeTotal = f.totalSpace; storeFree = f.usableSpace
        }
        trash = Trash.list(c)
    }

    fun scanFiles(c: Context) {
        if (scanCount >= 0 || !Access.files()) return
        scanCount = 0; dupes = null; gone.clear()
        scope.launch(Dispatchers.IO) {
            try { scan = Scanner.scan { scanCount = it } } catch (_: Exception) {}
            scanCount = -1; loadStorage(c)
        }
    }

    fun findDupes() {
        val r = scan ?: return; if (dupProg >= 0f) return
        dupProg = 0f
        scope.launch(Dispatchers.IO) { dupes = Scanner.duplicates(r) { dupProg = it }; dupProg = -1f }
    }

    fun loadDeep(c: Context) {
        if (deepBusy || !Access.dump(c)) return
        deepBusy = true
        scope.launch(Dispatchers.IO) {
            bs = try { BatteryStats.read() } catch (_: Exception) { null }
            sam = try { Samsung.read() } catch (_: Exception) { null }
            deepTried = true; deepBusy = false
            runCheckup(c)
        }
    }

    fun loadProc(c: Context) {
        if (!Access.dump(c)) return
        scope.launch(Dispatchers.IO) { procMem = ProcStats.memByProcess(); procCpu = ProcStats.cpu() }
    }

    fun runCheckup(c: Context) = scope.launch {
        val b = bat ?: Bat.read(c)
        val pm = c.packageManager
        val user = pm.getInstalledApplications(0).filter { it.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM == 0 }.map { it.packageName }.toSet()
        val fl = flags ?: Apps.flags(c, pm.getInstalledApplications(0).map { it.packageName }).also { flags = it }
        checks = try { Checkup.run(c, drain, b, fl, user, sam, bs) } catch (_: Exception) { emptyList() }
    }
}
