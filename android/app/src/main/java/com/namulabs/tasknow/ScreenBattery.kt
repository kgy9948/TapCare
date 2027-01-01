package com.namulabs.tasknow

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun lvColor(lv: Lv): Color { val p = LocalPal.current; return when (lv) { Lv.OK -> p.ok; Lv.INFO -> p.info; Lv.WARN -> p.warn; Lv.BAD -> p.danger } }

// =================== 홈 ===================
@Composable
fun HomeScreen(goTab: (Int) -> Unit) {
    val c = LocalContext.current; val p = LocalPal.current
    val tick = Hub.tick
    val usageOk = remember(tick) { Access.usage(c) }; val filesOk = remember(tick) { Access.files() }; val dumpOk = remember(tick) { Access.dump(c) }
    var mem by remember { mutableStateOf(Mem.read(c)) }
    LaunchedEffect(tick) { mem = Mem.read(c); Hub.loadUsage(c); Hub.loadStorage(c); Hub.loadApps(c); if (dumpOk && !Hub.deepTried) Hub.loadDeep(c) }
    var sheet by remember { mutableStateOf<String?>(null) }
    Page {
        if (!usageOk) item { NeedAccess(tr("사용 정보 접근 허용", "Allow usage access"), tr("어떤 앱이 배터리 · 데이터를 쓰는지, 앱 크기와 마지막 사용을 보려면 필요해요. 목록에서 TapCare 를 켜 주세요.", "Needed to see which apps use battery and data, app sizes and last use. Turn on TapCare in the list."), tr("허용하러 가기", "Allow")) { c.go(Access.usageIntent()) } }
        if (!filesOk) item { NeedAccess(tr("모든 파일 접근 허용", "Allow all files access"), tr("큰 파일 · 중복 · 폴더 크기를 찾고 정리하려면 필요해요.", "Needed to find and clean up large files, duplicates and folder sizes."), tr("허용하러 가기", "Allow")) { c.go(Access.filesIntent()) } }
        item {
            val b = Hub.bat
            NowCard(tr("배터리", "Battery"), trailing = { NowButton(tr("진단", "Details")) { Hub.batView = 0; goTab(1) } }) {
                if (b != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Ring(b.pct / 100f, color = if (b.pct < 20) p.danger else p.accent) { Text("${b.pct.toInt()}%", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = p.text) }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        KV(tr("상태", "Status"), b.statusText); KV(tr("온도", "Temperature"), "${f1(b.tempC.toDouble())}°C", if (b.tempC >= 40) p.danger else null)
                        b.currentMa?.let { KV(if (b.charging) tr("충전 전류", "Charging current") else tr("지금 소모", "Drain now"), "${kotlin.math.abs(it)} mA") }
                        LeftLine(short = true)
                        Hub.drain?.offRate?.let { KV(tr("화면 꺼짐 소모", "Screen-off drain"), tr("${f1(it)}%/시간", "${f1(it)}% per hour"), if (it >= 1.6) p.danger else if (it >= 0.8) p.warn else null) }
                        Hub.drain?.onRate?.let { KV(tr("화면 켜짐 소모", "Screen-on drain"), tr("${f1(it)}%/시간", "${f1(it)}% per hour")) }
                    }
                }
            }
        }
        if (Hub.nights.isNotEmpty()) item { NightHomeCard { Hub.batView = 1; goTab(1) } }
        val measured = Hub.measured()
        if (measured.isNotEmpty()) item {
            NowCard(tr("배터리를 많이 쓴 앱", "Apps that used the most battery"), Hub.measuredTitle + tr(" · 실제 측정 (mAh)", " · measured (mAh)"), trailing = { NowButton(tr("모두", "All")) { Hub.batView = 0; goTab(1) } }) {
                val mx = measured.first().mah
                measured.take(5).forEach { m -> RowItem(m.name, m.sub, "${f1(m.mah)} mAh", lead = { AppIcon(m.pkg, 30.dp) }, frac = (m.mah / mx).toFloat(),
                    onClick = m.pkg?.let { pk -> { sheet = pk } }) }
            }
        } else if (usageOk) item {
            NowCard(tr("배터리 의심 앱", "Suspected apps"), tr("최근 24시간 · 화면 꺼진 동안 실행 · 백그라운드 데이터 기준 (추정)", "Last 24 hours · from running with the screen off and background data (estimate)"), trailing = { NowButton(tr("모두", "All")) { Hub.batView = 0; goTab(1) } }) {
                if (Hub.usageBusy && Hub.suspects.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (Hub.suspects.isEmpty()) Hint(tr("눈에 띄는 앱이 없어요.", "Nothing stands out."))
                Hub.suspects.take(3).forEach { s -> RowItem(s.label, s.reasons.firstOrNull(), lead = { AppIcon(s.pkg) }) { sheet = s.pkg } }
            }
        }
        item {
            NowCard(tr("메모리", "Memory"), trailing = { NowButton(tr("정리", "Clean up")) { goTab(4) } }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val fr = mem.used.toFloat() / mem.total
                    Ring(fr, size = 72.dp) { Text("${(fr * 100).toInt()}%", fontWeight = FontWeight.Bold, color = p.text) }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) { KV(tr("사용 중", "In use"), fmtBytes(mem.used)); KV(tr("사용 가능", "Available"), fmtBytes(mem.avail)); KV(tr("전체", "Total"), fmtBytes(mem.total)) }
                }
            }
        }
        item {
            NowCard(tr("저장 공간", "Storage"), trailing = { NowButton(tr("정리", "Clean up")) { goTab(3) } }) {
                if (Hub.storeTotal > 0) {
                    val used = Hub.storeTotal - Hub.storeFree
                    KV(tr("사용 중", "In use"), "${fmtBytes(used)} / ${fmtBytes(Hub.storeTotal)}")
                    Meter(used.toFloat() / Hub.storeTotal, if (Hub.storeFree < Hub.storeTotal / 10) p.danger else null)
                }
                Hub.apps?.sortedByDescending { it.total }?.take(3)?.let { top ->
                    if (top.firstOrNull()?.total ?: 0 > 0) { SectionTitle(tr("가장 무거운 앱", "Largest apps")); top.forEach { a -> RowItem(a.label, right = fmtBytes(a.total), lead = { AppIcon(a.pkg, 30.dp) }) { sheet = a.pkg } } }
                }
            }
        }
        if (!dumpOk) item {
            NowCard(tr("정밀 분석 (선택)", "Deep analysis (optional)"), tr("Shizuku 로 한 번 허용하거나 PC 와 USB 로 연결해 명령 하나를 실행하면, 앱별 배터리 mAh · 깨우기(wakelock) · 삼성 일별 소모 기록 · 앱별 메모리까지 볼 수 있어요.", "Allow it once with Shizuku, or run one command from a PC over USB, to see battery mAh per app, wakelocks, Samsung's daily records and memory per app.")) {
                BtnRow { ShizukuButton(); NowButton(tr("자세히", "More")) { goTab(1) } }
                ShizukuNote()
                Text(ADB_GRANT, fontSize = 12.sp, color = p.text, fontWeight = FontWeight.Medium)
                BtnRow { NowButton(tr("명령 복사", "Copy command")) { c.copyText(ADB_GRANT) } }
            }
        }
    }
    sheet?.let { AppSheet(it) { sheet = null } }
}

// =================== 배터리 ===================
@Composable
fun BatteryScreen() {
    val c = LocalContext.current; val p = LocalPal.current
    val tick = Hub.tick
    val usageOk = remember(tick) { Access.usage(c) }; val dumpOk = remember(tick) { Access.dump(c) }
    var sheet by remember { mutableStateOf<String?>(null) }
    var range by rememberSaveable { mutableIntStateOf(1) }
    LaunchedEffect(tick) { Hub.loadUsage(c); if (dumpOk && !Hub.deepTried) Hub.loadDeep(c); if (Hub.checks == null) Hub.runCheckup(c) }
    LaunchedEffect(Hub.drain) { Hub.runCheckup(c) }
    Page {
        item { Choice(listOf(tr("지금", "Now"), tr("어젯밤", "Last night"), tr("전후 비교", "Before / after"), tr("충전", "Charging")), Hub.batView) { Hub.batView = it } }
        when (Hub.batView) {
            1 -> { nightView(usageOk) { sheet = it }; return@Page }
            2 -> { changeView(usageOk); return@Page }
            3 -> { item { HabitCard() }; item { ChargeCard() }; return@Page }
        }
        item {
            val b = Hub.bat ?: return@item
            NowCard(tr("지금 배터리", "Battery now")) {
                KV(tr("잔량", "Level"), "${f1(b.pct.toDouble())}%"); KV(tr("상태", "Status"), "${b.statusText} · ${b.plugText}")
                b.currentMa?.let { KV(if (b.charging) tr("충전 전류", "Charging current") else tr("소모 전류", "Drain"), "${kotlin.math.abs(it)} mA") }
                LeftLine()
                b.chargeLeftMs?.let { KV(tr("완충까지", "Until full"), fmtDur(it)) }
                KV(tr("온도", "Temperature"), "${f1(b.tempC.toDouble())}°C", if (b.tempC >= 40) p.danger else if (b.tempC >= 37) p.warn else null)
                KV(tr("전압", "Voltage"), "${b.voltMv} mV"); KV(tr("건강", "Health"), b.healthText)
                b.counterMah?.let { KV(tr("남은 전하", "Charge left"), "$it mAh") }
                b.designMah?.let { KV(tr("설계 용량", "Design capacity"), "$it mAh") }
                b.estFullMah?.let { e -> KV(tr("추정 완충 용량", "Estimated full capacity"), "$e mAh" + (b.designMah?.let { " (${e * 100 / it}%)" } ?: "")) }
                b.cycles?.let { KV(tr("충전 횟수", "Charge cycles"), tr("${it}회", "${it}")) }
                Hub.sam?.health?.let { KV(tr("배터리 수명 (삼성)", "Battery health (Samsung)"), "$it%", if (it < 80) p.danger else if (it < 90) p.warn else p.ok) }
                Hub.sam?.cycles?.let { KV(tr("충전 횟수 (누적 방전 ÷ 100%)", "Charge cycles (total discharge ÷ 100%)"), tr("약 ${it}회", "about ${it}")) }
                Hub.sam?.firstUse?.let { KV(tr("배터리 첫 사용", "Battery first used"), it) }
            }
        }
        item {
            NowCard(tr("잔량 기록", "Battery log"), tr("TapCare 가 ${Prefs.sampleMin}분마다 기록해요 · 초록 선 = 충전 중 · 회색 칸 = 화면 켜짐", "TapCare logs every ${Prefs.sampleMin} minutes · green line = charging · grey area = screen on")) {
                Choice(listOf(tr("12시간", "12 hours"), tr("24시간", "24 hours"), tr("3일", "3 days"), tr("7일", "7 days")), range) { range = it }
                val span = longArrayOf(12, 24, 72, 168)[range] * 3_600_000L; val now = System.currentTimeMillis()
                val s = Hub.samples.filter { it.t >= now - span }
                if (s.size < 2) Hint(tr("기록을 모으는 중이에요. 몇 시간 뒤에 다시 보세요.", "Collecting data. Check again in a few hours."))
                else {
                    val scr = Hub.usage?.screenOn ?: emptyList()
                    LineChart(s.map { it.t }, s.map { it.pct }, 0f, 100f, now - span, now, hl = { i -> s[i].chg || s[i - 1].chg }, hlColor = p.ok, shade = scr)
                    Row { Text(fmtTime(now - span), fontSize = 11.sp, color = p.sub, modifier = Modifier.weight(1f)); Text(tr("지금", "Now"), fontSize = 11.sp, color = p.sub) }
                }
                val d = Hub.drain
                if (d != null) {
                    SectionTitle(tr("소모 속도 (최근 7일, 충전 중 제외)", "Drain speed (last 7 days, without charging)"))
                    KV(tr("화면 꺼진 동안", "Screen off"), d.offRate?.let { tr("${f1(it)}%/시간 · ${DrainCalc.offVerdict(it).first}", "${f1(it)}% per hour · ${DrainCalc.offVerdict(it).first}") } ?: tr("자료 모으는 중 (${f1(d.offH)}시간)", "Collecting data (${f1(d.offH)} h)"),
                        d.offRate?.let { lvColor(arrayOf(Lv.OK, Lv.WARN, Lv.BAD)[DrainCalc.offVerdict(it).second]) })
                    KV(tr("화면 켜진 동안", "Screen on"), d.onRate?.let { tr("${f1(it)}%/시간 · ${DrainCalc.onVerdict(it).first}", "${f1(it)}% per hour · ${DrainCalc.onVerdict(it).first}") } ?: tr("자료 모으는 중 (${f1(d.onH)}시간)", "Collecting data (${f1(d.onH)} h)"),
                        d.onRate?.let { lvColor(arrayOf(Lv.OK, Lv.WARN, Lv.BAD)[DrainCalc.onVerdict(it).second]) })
                    d.allRate?.let { r -> KV(tr("평균", "Average"), tr("${f1(r)}%/시간 (100% → 0% 약 ${f1(100 / r)}시간)", "${f1(r)}% per hour (100% → 0% in about ${f1(100 / r)} h)")) }
                    Hint(tr("화면 꺼진 동안 시간당 1% 가 넘으면 백그라운드에서 뭔가 계속 깨어 있다는 뜻이에요.", "More than 1% per hour with the screen off means something keeps running in the background."))
                }
            }
        }
        if (Labs.planner) item { PlanCard() }
        item { DailyCard() }
        item { DeepCard(dumpOk) { sheet = it } }
        if (!usageOk) item { NeedAccess(tr("사용 정보 접근 허용", "Allow usage access"), tr("앱별로 화면 꺼진 동안 실행 시간 · 백그라운드 데이터를 보려면 필요해요.", "Needed to see how long each app runs with the screen off and its background data."), tr("허용하러 가기", "Allow")) { c.go(Access.usageIntent()) } }
        else {
            item {
                NowCard(tr("배터리 의심 앱", "Suspected apps"), tr("화면 꺼진 동안 실행 · 백그라운드 데이터 · 배터리 예외로 매긴 점수 (추정)", "Scored by running with the screen off, background data and battery exceptions (estimate)")) {
                    Choice(listOf(tr("24시간", "24 hours"), tr("3일", "3 days"), tr("7일", "7 days")), Hub.win) { Hub.win = it; Hub.usage = null; Hub.loadUsage(c) }
                    if (Hub.usageBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Hub.usage?.let { u ->
                        KV(tr("화면 켜진 시간", "Screen-on time"), fmtDur(u.screenOnMs)); KV(tr("화면 켠 횟수", "Screen turned on"), tr("${u.wakes}회", "${u.wakes} times"))
                        if (Hub.suspects.isEmpty()) Hint(tr("눈에 띄는 앱이 없어요.", "Nothing stands out."))
                    }
                    val mx = Hub.suspects.firstOrNull()?.score ?: 1.0
                    Hub.suspects.take(15).forEach { s ->
                        RowItem(s.label, s.reasons.joinToString(" · "), right = tr("${s.score.toInt().coerceAtLeast(1)}점", "${s.score.toInt().coerceAtLeast(1)} pts"), lead = { AppIcon(s.pkg) }, frac = (s.score / mx).toFloat()) { sheet = s.pkg }
                    }
                }
            }
            item {
                val u = Hub.usage ?: return@item
                NowCard(tr("화면에서 오래 쓴 앱", "Apps used longest on screen"), tr("화면 켜진 동안의 소모는 대부분 여기서 나와요", "Most of the drain with the screen on comes from these")) {
                    val list = Suspects.heavyUse(c, u).take(10); val mx = list.firstOrNull()?.fg ?: 1
                    list.forEach { a -> RowItem(Apps.label(c, a.pkg), tr("${a.launches}회 열림 · 데이터 ${fmtBytes(a.allBytes)}", "Opened ${a.launches} times · data ${fmtBytes(a.allBytes)}"), fmtDur(a.fg), lead = { AppIcon(a.pkg) },
                        frac = a.fg.toFloat() / mx) { sheet = a.pkg } }
                }
            }
        }
        item {
            NowCard(tr("배터리 점검", "Battery checkup"), tr("배터리를 많이 쓰게 만드는 설정 · 상태", "Settings and states that use a lot of battery")) {
                val ch = Hub.checks
                if (ch == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                ch?.forEach { k ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.padding(top = 5.dp)) { Dot(lvColor(k.lv)) }; Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(k.title, fontSize = 14.5.sp, color = p.text, fontWeight = FontWeight.Medium)
                            if (k.detail.isNotEmpty()) Hint(k.detail)
                        }
                        if (k.intent != null && k.lv != Lv.OK) { Spacer(Modifier.width(6.dp)); NowButton(tr("열기", "Open")) { c.go(k.intent) } }
                    }
                }
            }
        }
        item {
            NowCard(tr("바로 가기", "Shortcuts")) {
                BtnRow {
                    NowButton(tr("시스템 배터리 사용량", "System battery usage")) { c.go(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }
                    NowButton(tr("절전 모드", "Battery saver")) { c.go(Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS)) }
                    NowButton(tr("배터리 최적화 예외", "Battery optimization")) { c.go(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
                }
                BtnRow { NowButton(stringResource(R.string.report_btn), primary = true) { Report.share(c) } }
            }
        }
    }
    sheet?.let { AppSheet(it) { sheet = null } }
}

@Composable
fun DeepCard(dumpOk: Boolean, open: (String) -> Unit) {
    val c = LocalContext.current; val p = LocalPal.current
    if (!dumpOk) {
        NowCard(tr("정밀 분석 (한 번만 허용)", "Deep analysis (allow once)"), tr("Android 가 일반 앱에 앱별 배터리 mAh 를 주지 않아서, 권한을 한 번 열어 줘야 해요. 한 번이면 계속 유지돼요 (앱을 지우면 다시).", "Android does not give normal apps the battery mAh per app, so the permission must be opened once. It stays until the app is uninstalled.")) {
            SectionTitle(tr("PC 없이: Shizuku", "Without a PC: Shizuku"))
            Hint(tr("Shizuku 앱을 설치하고 '무선 디버깅으로 시작'을 한 뒤 아래 버튼을 누르세요. 허용한 뒤에는 Shizuku 를 꺼도 됩니다.", "Install the Shizuku app, start it with wireless debugging, then press the button below. You can close Shizuku afterwards."))
            BtnRow { ShizukuButton() }
            ShizukuNote()
            SectionTitle(tr("PC 로: adb", "With a PC: adb"))
            Hint(tr("1) 폰: 설정 › 휴대전화 정보 › 소프트웨어 정보 › '빌드 번호' 7번 → 개발자 옵션 › USB 디버깅 켜기\n2) PC: Android platform-tools(adb) 설치 후 USB 로 연결\n3) PC 명령 프롬프트에서:", "1) Phone: Settings › About phone › Software information › tap Build number 7 times → Developer options › turn on USB debugging\n2) PC: install Android platform-tools (adb) and connect over USB\n3) In the PC's command prompt:"))
            Text(ADB_GRANT, fontSize = 12.5.sp, color = p.text, fontWeight = FontWeight.Medium)
            BtnRow { NowButton(tr("명령 복사", "Copy command")) { c.copyText(ADB_GRANT) }; NowButton(tr("개발자 옵션", "Developer options")) { c.go(Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) } }
        }
        return
    }
    val bs = Hub.bs; val sam = Hub.sam
    NowCard(tr("정밀 분석", "Deep analysis"), tr("Android 배터리 통계", "Android battery statistics") + (if (sam != null) tr(" + 삼성 기기 관리 기록", " + Samsung Device Care records") else ""), trailing = {
        if (Hub.deepBusy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else NowButton(tr("새로 고침", "Refresh")) { Hub.loadDeep(c) } }) {
        if (Hub.deepBusy && bs == null) Hint(tr("읽는 중… (몇 초 걸려요)", "Reading… (takes a few seconds)"))
        if (Hub.deepTried && bs == null && sam == null) Hint(tr("읽지 못했어요. 이 폰에서는 dumpsys 가 막혀 있을 수 있어요.", "Could not read it. dumpsys may be blocked on this phone."))
        bs?.let { b ->
            SectionTitle(tr("마지막 완충 이후", "Since the last full charge"))
            KV(tr("배터리 사용 시간", "Time on battery"), fmtDur(b.onBatteryMs)); KV(tr("  그중 화면 꺼짐", "  of that, screen off"), fmtDur(b.screenOffMs))
            b.dischargeMah?.let { d -> KV(tr("쓴 양", "Used"), "${d.toInt()} mAh" + (b.capacity?.let { " (${(d * 100 / it).toInt()}%)" } ?: "")) }
            b.offMah?.let { KV(tr("  화면 꺼진 동안", "  with the screen off"), "${it.toInt()} mAh") }
            if (b.onBatteryMs > 0) KV(tr("블루투스 검색", "Bluetooth scanning"), "${fmtDur(b.btScanMs)} (${b.btScanMs * 100 / b.onBatteryMs}%)", if (b.btScanMs > b.onBatteryMs / 2) p.warn else null)
            KV(tr("깨우기(partial wakelock) 합계", "Partial wakelocks in total"), fmtDur(b.partialMs))
            if (b.global.isNotEmpty()) {
                SectionTitle(tr("부품별 (mAh)", "By part (mAh)"))
                val mx = b.global.first().second
                b.global.take(8).forEach { (k, v) -> RowItem(BatteryStats.ko(k), right = f1(v), frac = (v / mx).toFloat()) }
            }
            if (b.uids.isNotEmpty()) {
                SectionTitle(tr("앱별 (mAh)", "By app (mAh)"))
                val mx = b.uids.first().mah
                b.uids.take(15).forEach { u ->
                    val (name, pkg) = remember(u.uid) { Apps.uidName(c, u.uid) }
                    val sub = listOfNotNull(u.fgMs.takeIf { it > 0 }?.let { tr("화면 ${fmtDur(it)}", "Screen ${fmtDur(it)}") }, u.bgMs.takeIf { it > 0 }?.let { tr("백그라운드 ${fmtDur(it)}", "Background ${fmtDur(it)}") },
                        u.fgsMs.takeIf { it > 0 }?.let { tr("서비스 ${fmtDur(it)}", "Service ${fmtDur(it)}") }).joinToString(" · ").ifEmpty { null }
                    RowItem(name, sub, f1(u.mah), lead = { AppIcon(pkg, 30.dp) }, frac = (u.mah / mx).toFloat(), onClick = pkg?.let { { open(it) } })
                }
            }
            if (b.partial.isNotEmpty()) {
                SectionTitle(tr("오래 깨운 것 (wakelock)", "Kept the phone awake longest (wakelock)"))
                b.partial.take(8).forEach { w ->
                    val name = w.uid?.let { remember(it) { Apps.uidName(c, it).first } } ?: ""
                    RowItem(name, w.who.take(80), fmtDur(w.ms) + tr(" · ${w.times}회", " · ${w.times} times"))
                }
            }
        }
        sam?.let { s ->
            if (s.days.isNotEmpty()) {
                SectionTitle(tr("일별 소모 (삼성 기록)", "Drain by day (Samsung records)"))
                Hint(tr("날짜 · 쓴 양 · 화면 켜짐(소모%) · 화면 꺼짐(소모%)", "Date · used · screen on (drain %) · screen off (drain %)"))
                s.days.take(10).forEach { d ->
                    val offR = if (d.offMs > 0) d.offPct / (d.offMs / 3_600_000.0) else 0.0
                    RowItem(d.start.take(10), tr("켜짐 ${fmtDur(d.onMs)} (${f1(d.onPct)}%) · 꺼짐 ${fmtDur(d.offMs)} (${f1(d.offPct)}%, 시간당 ${f1(offR)}%)", "On ${fmtDur(d.onMs)} (${f1(d.onPct)}%) · off ${fmtDur(d.offMs)} (${f1(d.offPct)}%, ${f1(offR)}% per hour)"),
                        "${d.pct}%", if (offR >= 1.6) p.danger else null)
                }
            }
            s.periods.forEach { per ->
                if (per.apps.isEmpty()) return@forEach
                SectionTitle(per.title.replace("Stats since last charge from", tr("완충 이후", "Since full charge")).replace("Stats from", tr("기간", "Period")).replace(" to ", " ~ "))
                Hint(tr("배터리 ${per.totalPct}% 사용 · 화면 꺼진 동안 ${per.offPct}%", "Used ${per.totalPct}% · with the screen off ${per.offPct}%"))
                val mx = per.apps.maxOf { it.mah }
                per.apps.forEach { a ->
                    val (name, pkg) = remember(a.uid) { Apps.uidName(c, a.uid) }
                    val sub = listOf(a.fg.takeIf { it.isNotBlank() }?.let { tr("화면 $it", "Screen ${it}") }, a.bg.takeIf { it.isNotBlank() }?.let { tr("백그라운드 $it", "Background ${it}") }).filterNotNull().joinToString(" · ").ifEmpty { null }
                    RowItem(name, sub, "${f1(a.mah)} mAh", lead = { AppIcon(pkg, 30.dp) }, frac = (a.mah / mx).toFloat(), onClick = pkg?.let { { open(it) } })
                }
            }
            if (s.anomalies.isNotEmpty()) {
                SectionTitle(tr("삼성이 잡은 이상 앱 (최근 4개월)", "Apps Samsung flagged (last 4 months)"))
                s.anomalies.groupBy { it.pkg }.entries.sortedByDescending { it.value.size }.take(12).forEach { (pkg, l) ->
                    RowItem(Apps.label(c, pkg), l.map { it.kind }.distinct().joinToString(" · ") + tr(" · 마지막 ", " · last ") + l.first().time.take(10), tr("${l.size}회", "${l.size} times"),
                        lead = { AppIcon(pkg, 30.dp) }) { open(pkg) }
                }
            }
        }
    }
}

// =================== 충전 기록 · 일별 요약 ===================
@Composable
fun ChargeCard() {
    val p = LocalPal.current
    val all = Hub.charges
    NowCard(stringResource(R.string.charge_title), stringResource(R.string.charge_sub)) {
        if (all.isEmpty()) { Hint(stringResource(R.string.charge_none)); return@NowCard }
        val done = all.filter { !it.ongoing }
        if (done.isNotEmpty()) {
            KV(stringResource(R.string.charge_count), stringResource(R.string.charge_count_val, done.size, f1(done.map { it.speed }.average())))
            val caps = done.mapNotNull { it.capMah }
            if (caps.isNotEmpty()) {
                val avg = caps.average().toInt(); val design = Hub.bat?.designMah
                KV(stringResource(R.string.charge_cap_avg), stringResource(R.string.charge_cap_val, avg, caps.size) + (design?.let { " · ${avg * 100 / it}%" } ?: ""))
            }
            val full = done.sumOf { it.fullMs }
            if (full > 0) KV(stringResource(R.string.charge_full_time), fmtDur(full), if (full > 10 * 3_600_000L) p.warn else null)
            val hot = done.maxOf { it.maxTemp }
            KV(stringResource(R.string.charge_hot), "${f1(hot.toDouble())}°C", if (hot >= 42) p.danger else if (hot >= 38) p.warn else null)
        }
        Spacer(Modifier.height(4.dp))
        all.take(12).forEach { s ->
            RowItem("${s.from.toInt()}% → ${s.to.toInt()}%" + if (s.ongoing) " · " + stringResource(R.string.charge_now) else "",
                stringResource(R.string.charge_row_sub, fmtTime(s.start), fmtDur(s.ms), f1(s.speed), f1(s.maxTemp.toDouble())),
                right = s.capMah?.let { "≈ $it mAh" }, rightColor = p.sub, frac = (s.to / 100f))
        }
        Hint(stringResource(R.string.charge_hint))
    }
}

@Composable
fun DailyCard() {
    val days = Hub.daily
    NowCard(stringResource(R.string.daily_title), stringResource(R.string.daily_sub)) {
        if (days.isEmpty()) { Hint(stringResource(R.string.daily_none)); return@NowCard }
        val scr = days.mapNotNull { it.screenMs }
        if (scr.size >= 2) KV(stringResource(R.string.daily_avg), fmtDur(scr.drop(1).ifEmpty { scr }.average().toLong()))
        val mx = days.maxOf { it.used }.coerceAtLeast(1.0)
        days.forEach { d ->
            RowItem(Daily.dayName(d.day), stringResource(R.string.daily_row_sub, f1(d.used), f1(d.charged)),
                right = d.screenMs?.let { fmtDur(it) } ?: "-", frac = (d.used / mx).toFloat())
        }
        Hint(stringResource(R.string.daily_hint))
    }
}
