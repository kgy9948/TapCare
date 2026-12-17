package com.namulabs.tasknow

import android.app.ActivityManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 작업 관리자: 프로세스 · 성능 · 기기 */
@Composable
fun TaskScreen() {
    var view by rememberSaveable { mutableIntStateOf(0) }
    Column {
        Box(Modifier.padding(horizontal = 14.dp, vertical = 4.dp)) { Choice(listOf("프로세스", "성능", "기기"), view) { view = it } }
        when (view) { 0 -> ProcessView(); 1 -> PerfView(); else -> DeviceView() }
    }
}

private fun kb(k: Long) = fmtBytes(k * 1024)
private fun mhz(khz: Long?) = khz?.let { if (it >= 1_000_000) String.format("%.2f GHz", it / 1e6) else "${it / 1000} MHz" } ?: "—"

// ─────────────── 프로세스 ───────────────
@Composable
private fun ProcessView() {
    val c = LocalContext.current; val p = LocalPal.current
    val dump = remember(Hub.tick) { Access.dump(c) }
    var snap by remember { mutableStateOf<TaskSnap?>(null) }
    var sort by rememberSaveable { mutableIntStateOf(0) }   // 0 CPU · 1 메모리 · 2 이름
    var showSys by rememberSaveable { mutableStateOf(false) }
    var sel by remember { mutableStateOf<ProcGroup?>(null) }
    var msg by remember { mutableStateOf<String?>(null) }
    var live by remember { mutableStateOf(true) }
    LaunchedEffect(dump, live) {
        if (!dump) return@LaunchedEffect
        var first = true
        while (live) {
            runCatching { withContext(Dispatchers.IO) { TaskMgr.snapshot(c, true) } }
                .onSuccess { snap = it }.onFailure { android.util.Log.e("TaskNow", "process snapshot failed", it) }
            first = false; delay(3000)
        }
    }
    Page {
        if (!dump) {
            item {
                NowCard("프로세스를 보려면 정밀 분석 허용이 필요해요",
                    "Android 는 다른 앱의 프로세스를 숨겨요. Shizuku 로 한 번 허용하거나, PC 에 폰을 연결하고 아래 명령을 한 번 실행하면 Windows 작업 관리자처럼 모든 프로세스 · CPU · 메모리를 볼 수 있어요.") {
                    BtnRow { ShizukuButton() }
                    ShizukuNote()
                    Text(ADB_GRANT, fontSize = 12.5.sp, color = p.accent); NowButton("명령 복사") { c.copyText(ADB_GRANT) }
                    Hint("허용하지 않아도 '메모리' 탭의 메모리 정리와 '앱' 탭의 앱 관리는 쓸 수 있어요.")
                }
            }
            return@Page
        }
        val s = snap
        if (s == null) { item { NowCard("불러오는 중…") { LinearProgressIndicator(Modifier.fillMaxWidth()) } }; return@Page }
        if (s.groups.isEmpty()) {
            item {
                NowCard("Android 가 프로세스 정보를 막았어요", Deep.denied?.let { if (it.contains("USAGE_STATS")) "이 폰은 DUMP 와 함께 '사용 정보' 권한도 adb 로 허용해야 해요." else it.take(160) }
                    ?: "프로세스 정보를 읽지 못했어요.") {
                    Text(ADB_GRANT, fontSize = 12.5.sp, color = p.accent); NowButton("명령 복사") { c.copyText(ADB_GRANT) }
                    BtnRow { ShizukuButton() }
                    ShizukuNote()
                    Hint("Shizuku 로 허용하거나, PC 에 폰을 연결하고 위 명령을 한 번 실행한 뒤 TaskNow 를 다시 여세요.")
                }
            }
            return@Page
        }
        val m = Mem.read(c)
        item {
            NowCard {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Column(Modifier.weight(1f)) {
                        val clk = remember(s.at) { Perf.coresNow().filter { it.curKhz != null && (it.maxKhz ?: 0) > 0 }.map { it.curKhz!!.toFloat() / it.maxKhz!! }.takeIf { it.isNotEmpty() }?.average() }
                        Text(if (s.cpuOk) "CPU" else "CPU 클럭", color = p.sub, fontSize = 12.5.sp)
                        val v = if (s.cpuOk) s.cpuTotal?.div(100) else clk
                        Text(v?.let { "${(it * 100).toInt()}%" } ?: "—", fontWeight = FontWeight.Bold, fontSize = 24.sp, color = p.text)
                        Meter((v ?: 0.0).toFloat().coerceIn(0f, 1f))
                    }
                    Column(Modifier.weight(1f)) {
                        Text("메모리", color = p.sub, fontSize = 12.5.sp)
                        Text("${(m.used * 100 / m.total)}%", fontWeight = FontWeight.Bold, fontSize = 24.sp, color = p.text)
                        Meter(m.used.toFloat() / m.total)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("프로세스", color = p.sub, fontSize = 12.5.sp)
                        Text("${s.groups.sumOf { it.procs.size }}", fontWeight = FontWeight.Bold, fontSize = 24.sp, color = p.text)
                        Text("앱 ${s.groups.count { it.cat < 3 }}개", color = p.sub, fontSize = 12.sp)
                    }
                }
                Hint(if (s.cpuOk) "CPU 는 최근 1분 평균이에요 (Android 기준). 3초마다 새로 고침 · 메모리는 20초마다."
                     else "이 Android 버전은 앱이 프로세스별 CPU 를 읽지 못하게 막아요 — CPU 는 코어 클럭(최대 대비)으로 보여요. 메모리는 Android 가 주기적으로 잰 값(RSS)이에요.")
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) { if (s.cpuOk) Choice(listOf("CPU", "메모리", "이름"), sort) { sort = it } else Choice(listOf("메모리", "이름"), (sort - 1).coerceAtLeast(0)) { sort = it + 1 } }
                FilterChip(showSys, { showSys = !showSys }, label = { Text("시스템") })
            }
        }
        msg?.let { t -> item { Text(t, color = p.accent, fontSize = 13.sp) } }
        for (cat in 0..3) {
            if (cat == 3 && !showSys) continue
            val gs = s.groups.filter { it.cat == cat }.let { l ->
                when (if (!s.cpuOk && sort == 0) 1 else sort) { 0 -> l.sortedWith(compareByDescending<ProcGroup> { it.cpu }.thenByDescending { it.memKb }); 1 -> l.sortedByDescending { it.memKb }; else -> l.sortedBy { it.label.lowercase() } } }
            if (gs.isEmpty()) continue
            item { SectionTitle("${TaskMgr.CAT[cat]} · ${gs.size}") }
            item {
                NowCard {
                    val maxMem = (s.groups.maxOfOrNull { it.memKb } ?: 1L).coerceAtLeast(1)
                    gs.take(if (cat == 3) 60 else 200).forEach { g ->
                        RowItem(g.label, sub = (if (g.procs.size > 1) "프로세스 ${g.procs.size}개 · " else "") + TaskMgr.stateText(g.procs.minBy { TaskMgr.rank(it.adj) }),
                            right = (if (s.cpuOk) "${String.format("%.1f", g.cpu)}%  " else "") + (if (g.memKb > 0) kb(g.memKb) else "—"),
                            rightColor = if (g.cpu >= 15) p.danger else if (g.cpu >= 5) p.warn else null,
                            lead = { AppIcon(g.pkg, 32.dp) }, frac = g.memKb.toFloat() / maxMem, onClick = { sel = g })
                    }
                }
            }
        }
        item { Hint("앱을 누르면 프로세스 · 끝내기 · 강제 중지. 캐시된 앱은 Android 가 메모리가 모자랄 때 알아서 정리해요.") }
    }
    sel?.let { g -> ProcSheet(g, snap?.cpuOk != false, { sel = null }) { t -> msg = t; sel = null } }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ProcSheet(g: ProcGroup, cpuOk: Boolean, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    val c = LocalContext.current; val p = LocalPal.current
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surface) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(g.pkg, 44.dp); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(g.label, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = p.text)
                    Text(g.pkg ?: "시스템 프로세스", fontSize = 12.sp, color = p.sub)
                }
            }
            if (cpuOk) KV("CPU (최근 1분)", String.format("%.1f%%", g.cpu))
            KV("메모리", if (g.memKb > 0) kb(g.memKb) else "—")
            SectionTitle("프로세스 ${g.procs.size}개")
            g.procs.forEach { pr ->
                RowItem(pr.name.substringAfter(':', "기본").let { if (pr.name.contains(':')) ":$it" else pr.name },
                    sub = "PID ${pr.pid} · ${TaskMgr.stateText(pr)}", right = (if (cpuOk) "${String.format("%.1f", pr.cpu)}%  " else "") + (if (pr.memKb > 0) kb(pr.memKb) else "—"))
            }
            Spacer(Modifier.height(6.dp))
            g.pkg?.let { pkg ->
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (pkg != c.packageName) NowButton("끝내기", primary = true) {
                        Hub.scope.launch(Dispatchers.IO) {
                            val before = Mem.read(c).avail
                            runCatching { c.getSystemService(ActivityManager::class.java).killBackgroundProcesses(pkg) }
                            delay(1000)
                            val freed = (Mem.read(c).avail - before).coerceAtLeast(0)
                            withContext(Dispatchers.Main) { onDone(if (g.cat == 0) "${g.label}: 화면에 보이는 앱은 끝낼 수 없어요 — '강제 중지'를 쓰세요" else "${g.label} 을(를) 끝냈어요 (${fmtBytes(freed)} 확보)") }
                        }
                    }
                    NowButton("앱 정보 · 강제 중지") { c.go(appInfoIntent(pkg)) }
                    c.packageManager.getLaunchIntentForPackage(pkg)?.let { li -> NowButton("열기") { c.go(li) } }
                }
                Hint("'끝내기'는 백그라운드 · 캐시된 프로세스만 끝내요. 서비스는 다시 켜질 수 있어요.")
            } ?: Hint("시스템 프로세스는 끝낼 수 없어요.")
        }
    }
}

// ─────────────── 성능 ───────────────
@Composable
private fun PerfView() {
    val c = LocalContext.current; val p = LocalPal.current
    val dump = remember(Hub.tick) { Access.dump(c) }
    val clusters = remember { Perf.clusters() }
    var cores by remember { mutableStateOf(Perf.coresNow()) }
    val freqHist = remember { mutableStateListOf<Float>() }       // 평균 클럭 비율
    var gpu by remember { mutableStateOf(Perf.gpuBusy()) }
    val gpuHist = remember { mutableStateListOf<Float>() }
    var m by remember { mutableStateOf(Mem.read(c)) }
    val memHist = remember { mutableStateListOf<Float>() }
    var cpuTot by remember { mutableStateOf<Double?>(null) }
    var temps by remember { mutableStateOf<List<TempNow>>(emptyList()) }
    var therm by remember { mutableStateOf(Perf.thermal(c)) }
    LaunchedEffect(Unit) {
        var n = 0
        while (true) { runCatching {
            cores = withContext(Dispatchers.IO) { Perf.coresNow() }
            val withMax = cores.filter { it.curKhz != null && (it.maxKhz ?: 0) > 0 }
            if (withMax.isNotEmpty()) { freqHist += withMax.map { it.curKhz!!.toFloat() / it.maxKhz!! }.average().toFloat(); if (freqHist.size > 90) freqHist.removeAt(0) }
            gpu = Perf.gpuBusy(); gpu?.let { gpuHist += it / 100f; if (gpuHist.size > 90) gpuHist.removeAt(0) }
            m = Mem.read(c); memHist += m.used.toFloat() / m.total; if (memHist.size > 90) memHist.removeAt(0)
            if (n % 5 == 0) {
                therm = Perf.thermal(c)
                if (dump) withContext(Dispatchers.IO) {
                    temps = Perf.temps()
                    var t: Double? = null
                    Deep.run("cpuinfo", timeoutS = 5) { l -> Regex("^\\s*([\\d.]+)% TOTAL").find(l)?.let { t = it.groupValues[1].toDouble() } }
                    cpuTot = t
                }
            }
        }.onFailure { android.util.Log.e("TaskNow", "perf sample failed", it) }
            n++; delay(1000)
        }
    }
    Page {
        item {
            NowCard("CPU · ${DeviceInfo.socName()}", "${cores.size}코어 · " + clusters.joinToString(" + ") { "${it.cpus.size}×${mhz(it.maxKhz)}" }) {
                if (cores.all { it.curKhz == null }) Hint("이 폰은 앱이 CPU 클럭을 읽지 못하게 막아 두었어요.")
                else {
                    // 코어별 현재 클럭 막대 (최대 대비)
                    cores.chunked(4).forEach { row ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { co ->
                                Column(Modifier.weight(1f)) {
                                    Text("코어 ${co.cpu}", fontSize = 11.5.sp, color = p.sub)
                                    Text(if (!co.online) "꺼짐" else mhz(co.curKhz), fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, color = p.text)
                                    Meter(if (co.online && co.curKhz != null && (co.maxKhz ?: 0) > 0) co.curKhz.toFloat() / co.maxKhz!! else 0f, height = 5.dp)
                                }
                            }
                            repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                        }
                    }
                    Spark(freqHist.toList(), 1f, 60.dp)
                    Hint("평균 클럭 (최대 대비) · 최근 90초")
                }
                cpuTot?.let { KV("CPU 사용률 (최근 1분)", "${it.toInt()}%") }
            }
        }
        item {
            NowCard("GPU", DeviceInfo.gpu()?.renderer) {
                if (gpu == null) Hint("이 폰은 GPU 사용률을 앱에 보여 주지 않아요.")
                else { KV("사용률", "$gpu%"); Spark(gpuHist.toList(), 1f, 60.dp, p.warn) }
                Perf.gpuMaxHz()?.let { KV("최대 클럭", "${it / 1_000_000} MHz") }
            }
        }
        item {
            NowCard("메모리") {
                KV("사용 중", "${fmtBytes(m.used)} / ${fmtBytes(m.total)}"); KV("사용 가능", fmtBytes(m.avail))
                Spark(memHist.toList(), 1f, 50.dp)
            }
        }
        item {
            NowCard("온도", "발열 상태: " + Perf.thermalText(therm.first) + (therm.second?.let { " · 여유 ${(100 - it * 100).toInt().coerceIn(0, 100)}%" } ?: "")) {
                Hub.bat?.let { b -> KV("배터리", String.format("%.1f°C", b.tempC)) }
                if (temps.isEmpty()) Hint(if (dump) "센서 온도를 읽지 못했어요." else "CPU · 표면 · 통신 칩 온도는 정밀 분석(DUMP)을 허용하면 보여요.")
                temps.forEach { t -> KV("${Perf.tempKind(t.type)} (${t.name})", String.format("%.1f°C", t.celsius),
                    if (t.celsius >= 45) p.danger else if (t.celsius >= 40) p.warn else null) }
            }
        }
        item {
            Hub.bat?.let { b ->
                NowCard("배터리") {
                    KV("잔량", "${b.pct.toInt()}%"); KV("전압", "${b.voltMv} mV")
                    b.currentMa?.let { KV("전류", "$it mA") }
                }
            }
        }
    }
}

// ─────────────── 기기 (CPU-Z) ───────────────
@Composable
private fun DeviceView() {
    val c = LocalContext.current; val p = LocalPal.current
    val gpu by produceState<GpuInfo?>(null) { value = withContext(Dispatchers.Default) { DeviceInfo.gpu() } }
    val clusters = remember { Perf.clusters() }
    val sensors = remember { DeviceInfo.sensors(c) }
    var allSensors by remember { mutableStateOf(false) }
    Page {
        item {
            NowCard("SoC") {
                KV("이름", DeviceInfo.socName()); KV("모델", DeviceInfo.socModel()); KV("제조사", DeviceInfo.socMaker())
                KV("코어", "${Perf.cores}개"); KV("ABI", android.os.Build.SUPPORTED_ABIS.firstOrNull() ?: "-")
                clusters.forEachIndexed { i, cl -> KV("클러스터 ${i + 1} (코어 ${cl.cpus.joinToString(",")})", "${mhz(cl.minKhz)} ~ ${mhz(cl.maxKhz)}") }
            }
        }
        item {
            NowCard("GPU") {
                val g = gpu
                if (g == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else { KV("이름", g.renderer); KV("제조사", g.vendor); KV("OpenGL ES", g.version); KV("확장 기능", "${g.exts}개") }
                Perf.gpuMaxHz()?.let { KV("최대 클럭", "${it / 1_000_000} MHz") }
            }
        }
        item { NowCard("화면") { DeviceInfo.display(c).forEach { (k, v) -> KV(k, v) } } }
        item { NowCard("시스템") { DeviceInfo.system(c).forEach { (k, v) -> KV(k, v) } } }
        item {
            NowCard("기능") { val f = DeviceInfo.features(c); Text(if (f.isEmpty()) "-" else f.joinToString(" · "), color = p.text, fontSize = 14.sp) }
        }
        item {
            NowCard("센서 ${sensors.size}개") {
                (if (allSensors) sensors else sensors.take(8)).forEach { s -> RowItem(s.name, sub = s.vendor) }
                if (sensors.size > 8) NowButton(if (allSensors) "접기" else "모두 보기") { allSensors = !allSensors }
            }
        }
    }
}
