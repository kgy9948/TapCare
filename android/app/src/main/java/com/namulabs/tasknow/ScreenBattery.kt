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
        if (!usageOk) item { NeedAccess("사용 정보 접근 허용", "어떤 앱이 배터리 · 데이터를 쓰는지, 앱 크기와 마지막 사용을 보려면 필요해요. 목록에서 TaskNow 를 켜 주세요.", "허용하러 가기") { c.go(Access.usageIntent()) } }
        if (!filesOk) item { NeedAccess("모든 파일 접근 허용", "큰 파일 · 중복 · 폴더 크기를 찾고 정리하려면 필요해요.", "허용하러 가기") { c.go(Access.filesIntent()) } }
        item {
            val b = Hub.bat
            NowCard("배터리", trailing = { NowButton("진단") { goTab(1) } }) {
                if (b != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Ring(b.pct / 100f, color = if (b.pct < 20) p.danger else p.accent) { Text("${b.pct.toInt()}%", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = p.text) }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        KV("상태", b.statusText); KV("온도", "${f1(b.tempC.toDouble())}°C", if (b.tempC >= 40) p.danger else null)
                        b.currentMa?.let { KV(if (b.charging) "충전 전류" else "지금 소모", "${kotlin.math.abs(it)} mA") }
                        Hub.drain?.offRate?.let { KV("화면 꺼짐 소모", "${f1(it)}%/시간", if (it >= 1.6) p.danger else if (it >= 0.8) p.warn else null) }
                        Hub.drain?.onRate?.let { KV("화면 켜짐 소모", "${f1(it)}%/시간") }
                    }
                }
            }
        }
        val measured = Hub.measured()
        if (measured.isNotEmpty()) item {
            NowCard("배터리를 많이 쓴 앱", Hub.measuredTitle + " · 실제 측정 (mAh)", trailing = { NowButton("모두") { goTab(1) } }) {
                val mx = measured.first().mah
                measured.take(5).forEach { m -> RowItem(m.name, m.sub, "${f1(m.mah)} mAh", lead = { AppIcon(m.pkg, 30.dp) }, frac = (m.mah / mx).toFloat(),
                    onClick = m.pkg?.let { pk -> { sheet = pk } }) }
            }
        } else if (usageOk) item {
            NowCard("배터리 의심 앱", "최근 24시간 · 화면 꺼진 동안 실행 · 백그라운드 데이터 기준 (추정)", trailing = { NowButton("모두") { goTab(1) } }) {
                if (Hub.usageBusy && Hub.suspects.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                else if (Hub.suspects.isEmpty()) Hint("눈에 띄는 앱이 없어요.")
                Hub.suspects.take(3).forEach { s -> RowItem(s.label, s.reasons.firstOrNull(), lead = { AppIcon(s.pkg) }) { sheet = s.pkg } }
            }
        }
        item {
            NowCard("메모리", trailing = { NowButton("정리") { goTab(4) } }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val fr = mem.used.toFloat() / mem.total
                    Ring(fr, size = 72.dp) { Text("${(fr * 100).toInt()}%", fontWeight = FontWeight.Bold, color = p.text) }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) { KV("사용 중", fmtBytes(mem.used)); KV("사용 가능", fmtBytes(mem.avail)); KV("전체", fmtBytes(mem.total)) }
                }
            }
        }
        item {
            NowCard("저장 공간", trailing = { NowButton("정리") { goTab(3) } }) {
                if (Hub.storeTotal > 0) {
                    val used = Hub.storeTotal - Hub.storeFree
                    KV("사용 중", "${fmtBytes(used)} / ${fmtBytes(Hub.storeTotal)}")
                    Meter(used.toFloat() / Hub.storeTotal, if (Hub.storeFree < Hub.storeTotal / 10) p.danger else null)
                }
                Hub.apps?.sortedByDescending { it.total }?.take(3)?.let { top ->
                    if (top.firstOrNull()?.total ?: 0 > 0) { SectionTitle("가장 무거운 앱"); top.forEach { a -> RowItem(a.label, right = fmtBytes(a.total), lead = { AppIcon(a.pkg, 30.dp) }) { sheet = a.pkg } } }
                }
            }
        }
        if (!dumpOk) item {
            NowCard("정밀 분석 (선택)", "Shizuku 로 한 번 허용하거나 PC 와 USB 로 연결해 명령 하나를 실행하면, 앱별 배터리 mAh · 깨우기(wakelock) · 삼성 일별 소모 기록 · 앱별 메모리까지 볼 수 있어요.") {
                BtnRow { ShizukuButton(); NowButton("자세히") { goTab(1) } }
                ShizukuNote()
                Text(ADB_GRANT, fontSize = 12.sp, color = p.text, fontWeight = FontWeight.Medium)
                BtnRow { NowButton("명령 복사") { c.copyText(ADB_GRANT) } }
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
        item {
            val b = Hub.bat ?: return@item
            NowCard("지금 배터리") {
                KV("잔량", "${f1(b.pct.toDouble())}%"); KV("상태", "${b.statusText} · ${b.plugText}")
                b.currentMa?.let { KV(if (b.charging) "충전 전류" else "소모 전류", "${kotlin.math.abs(it)} mA") }
                b.chargeLeftMs?.let { KV("완충까지", fmtDur(it)) }
                KV("온도", "${f1(b.tempC.toDouble())}°C", if (b.tempC >= 40) p.danger else if (b.tempC >= 37) p.warn else null)
                KV("전압", "${b.voltMv} mV"); KV("건강", b.healthText)
                b.counterMah?.let { KV("남은 전하", "$it mAh") }
                b.designMah?.let { KV("설계 용량", "$it mAh") }
                b.estFullMah?.let { e -> KV("추정 완충 용량", "$e mAh" + (b.designMah?.let { " (${e * 100 / it}%)" } ?: "")) }
                b.cycles?.let { KV("충전 횟수", "${it}회") }
                Hub.sam?.health?.let { KV("배터리 수명 (삼성)", "$it%", if (it < 80) p.danger else if (it < 90) p.warn else p.ok) }
                Hub.sam?.cycles?.let { KV("충전 횟수 (누적 방전 ÷ 100%)", "약 ${it}회") }
                Hub.sam?.firstUse?.let { KV("배터리 첫 사용", it) }
            }
        }
        item {
            NowCard("잔량 기록", "TaskNow 가 ${Prefs.sampleMin}분마다 기록해요 · 초록 선 = 충전 중 · 회색 칸 = 화면 켜짐") {
                Choice(listOf("12시간", "24시간", "3일", "7일"), range) { range = it }
                val span = longArrayOf(12, 24, 72, 168)[range] * 3_600_000L; val now = System.currentTimeMillis()
                val s = Hub.samples.filter { it.t >= now - span }
                if (s.size < 2) Hint("기록을 모으는 중이에요. 몇 시간 뒤에 다시 보세요.")
                else {
                    val scr = Hub.usage?.screenOn ?: emptyList()
                    LineChart(s.map { it.t }, s.map { it.pct }, 0f, 100f, now - span, now, hl = { i -> s[i].chg || s[i - 1].chg }, hlColor = p.ok, shade = scr)
                    Row { Text(fmtTime(now - span), fontSize = 11.sp, color = p.sub, modifier = Modifier.weight(1f)); Text("지금", fontSize = 11.sp, color = p.sub) }
                }
                val d = Hub.drain
                if (d != null) {
                    SectionTitle("소모 속도 (최근 7일, 충전 중 제외)")
                    KV("화면 꺼진 동안", d.offRate?.let { "${f1(it)}%/시간 · ${DrainCalc.offVerdict(it).first}" } ?: "자료 모으는 중 (${f1(d.offH)}시간)",
                        d.offRate?.let { lvColor(arrayOf(Lv.OK, Lv.WARN, Lv.BAD)[DrainCalc.offVerdict(it).second]) })
                    KV("화면 켜진 동안", d.onRate?.let { "${f1(it)}%/시간 · ${DrainCalc.onVerdict(it).first}" } ?: "자료 모으는 중 (${f1(d.onH)}시간)",
                        d.onRate?.let { lvColor(arrayOf(Lv.OK, Lv.WARN, Lv.BAD)[DrainCalc.onVerdict(it).second]) })
                    d.allRate?.let { r -> KV("평균", "${f1(r)}%/시간 (100% → 0% 약 ${f1(100 / r)}시간)") }
                    Hint("화면 꺼진 동안 시간당 1% 가 넘으면 백그라운드에서 뭔가 계속 깨어 있다는 뜻이에요.")
                }
            }
        }
        item { ChargeCard() }
        item { DailyCard() }
        item { DeepCard(dumpOk) { sheet = it } }
        if (!usageOk) item { NeedAccess("사용 정보 접근 허용", "앱별로 화면 꺼진 동안 실행 시간 · 백그라운드 데이터를 보려면 필요해요.", "허용하러 가기") { c.go(Access.usageIntent()) } }
        else {
            item {
                NowCard("배터리 의심 앱", "화면 꺼진 동안 실행 · 백그라운드 데이터 · 배터리 예외로 매긴 점수 (추정)") {
                    Choice(listOf("24시간", "3일", "7일"), Hub.win) { Hub.win = it; Hub.usage = null; Hub.loadUsage(c) }
                    if (Hub.usageBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Hub.usage?.let { u ->
                        KV("화면 켜진 시간", fmtDur(u.screenOnMs)); KV("화면 켠 횟수", "${u.wakes}회")
                        if (Hub.suspects.isEmpty()) Hint("눈에 띄는 앱이 없어요.")
                    }
                    val mx = Hub.suspects.firstOrNull()?.score ?: 1.0
                    Hub.suspects.take(15).forEach { s ->
                        RowItem(s.label, s.reasons.joinToString(" · "), right = "${s.score.toInt().coerceAtLeast(1)}점", lead = { AppIcon(s.pkg) }, frac = (s.score / mx).toFloat()) { sheet = s.pkg }
                    }
                }
            }
            item {
                val u = Hub.usage ?: return@item
                NowCard("화면에서 오래 쓴 앱", "화면 켜진 동안의 소모는 대부분 여기서 나와요") {
                    val list = Suspects.heavyUse(c, u).take(10); val mx = list.firstOrNull()?.fg ?: 1
                    list.forEach { a -> RowItem(Apps.label(c, a.pkg), "${a.launches}회 열림 · 데이터 ${fmtBytes(a.allBytes)}", fmtDur(a.fg), lead = { AppIcon(a.pkg) },
                        frac = a.fg.toFloat() / mx) { sheet = a.pkg } }
                }
            }
        }
        item {
            NowCard("배터리 점검", "배터리를 많이 쓰게 만드는 설정 · 상태") {
                val ch = Hub.checks
                if (ch == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                ch?.forEach { k ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                        Column(Modifier.padding(top = 5.dp)) { Dot(lvColor(k.lv)) }; Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(k.title, fontSize = 14.5.sp, color = p.text, fontWeight = FontWeight.Medium)
                            if (k.detail.isNotEmpty()) Hint(k.detail)
                        }
                        if (k.intent != null && k.lv != Lv.OK) { Spacer(Modifier.width(6.dp)); NowButton("열기") { c.go(k.intent) } }
                    }
                }
            }
        }
        item {
            NowCard("바로 가기") {
                BtnRow {
                    NowButton("시스템 배터리 사용량") { c.go(Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }
                    NowButton("절전 모드") { c.go(Intent(android.provider.Settings.ACTION_BATTERY_SAVER_SETTINGS)) }
                    NowButton("배터리 최적화 예외") { c.go(Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }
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
        NowCard("정밀 분석 (한 번만 허용)", "Android 가 일반 앱에 앱별 배터리 mAh 를 주지 않아서, 권한을 한 번 열어 줘야 해요. 한 번이면 계속 유지돼요 (앱을 지우면 다시).") {
            SectionTitle("PC 없이: Shizuku")
            Hint("Shizuku 앱을 설치하고 '무선 디버깅으로 시작'을 한 뒤 아래 버튼을 누르세요. 허용한 뒤에는 Shizuku 를 꺼도 됩니다.")
            BtnRow { ShizukuButton() }
            ShizukuNote()
            SectionTitle("PC 로: adb")
            Hint("1) 폰: 설정 › 휴대전화 정보 › 소프트웨어 정보 › '빌드 번호' 7번 → 개발자 옵션 › USB 디버깅 켜기\n2) PC: Android platform-tools(adb) 설치 후 USB 로 연결\n3) PC 명령 프롬프트에서:")
            Text(ADB_GRANT, fontSize = 12.5.sp, color = p.text, fontWeight = FontWeight.Medium)
            BtnRow { NowButton("명령 복사") { c.copyText(ADB_GRANT) }; NowButton("개발자 옵션") { c.go(Intent(android.provider.Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) } }
        }
        return
    }
    val bs = Hub.bs; val sam = Hub.sam
    NowCard("정밀 분석", "Android 배터리 통계" + (if (sam != null) " + 삼성 기기 관리 기록" else ""), trailing = {
        if (Hub.deepBusy) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp) else NowButton("새로 고침") { Hub.loadDeep(c) } }) {
        if (Hub.deepBusy && bs == null) Hint("읽는 중… (몇 초 걸려요)")
        if (Hub.deepTried && bs == null && sam == null) Hint("읽지 못했어요. 이 폰에서는 dumpsys 가 막혀 있을 수 있어요.")
        bs?.let { b ->
            SectionTitle("마지막 완충 이후")
            KV("배터리 사용 시간", fmtDur(b.onBatteryMs)); KV("  그중 화면 꺼짐", fmtDur(b.screenOffMs))
            b.dischargeMah?.let { d -> KV("쓴 양", "${d.toInt()} mAh" + (b.capacity?.let { " (${(d * 100 / it).toInt()}%)" } ?: "")) }
            b.offMah?.let { KV("  화면 꺼진 동안", "${it.toInt()} mAh") }
            if (b.onBatteryMs > 0) KV("블루투스 검색", "${fmtDur(b.btScanMs)} (${b.btScanMs * 100 / b.onBatteryMs}%)", if (b.btScanMs > b.onBatteryMs / 2) p.warn else null)
            KV("깨우기(partial wakelock) 합계", fmtDur(b.partialMs))
            if (b.global.isNotEmpty()) {
                SectionTitle("부품별 (mAh)")
                val mx = b.global.first().second
                b.global.take(8).forEach { (k, v) -> RowItem(BatteryStats.ko(k), right = f1(v), frac = (v / mx).toFloat()) }
            }
            if (b.uids.isNotEmpty()) {
                SectionTitle("앱별 (mAh)")
                val mx = b.uids.first().mah
                b.uids.take(15).forEach { u ->
                    val (name, pkg) = remember(u.uid) { Apps.uidName(c, u.uid) }
                    val sub = listOfNotNull(u.fgMs.takeIf { it > 0 }?.let { "화면 ${fmtDur(it)}" }, u.bgMs.takeIf { it > 0 }?.let { "백그라운드 ${fmtDur(it)}" },
                        u.fgsMs.takeIf { it > 0 }?.let { "서비스 ${fmtDur(it)}" }).joinToString(" · ").ifEmpty { null }
                    RowItem(name, sub, f1(u.mah), lead = { AppIcon(pkg, 30.dp) }, frac = (u.mah / mx).toFloat(), onClick = pkg?.let { { open(it) } })
                }
            }
            if (b.partial.isNotEmpty()) {
                SectionTitle("오래 깨운 것 (wakelock)")
                b.partial.take(8).forEach { w ->
                    val name = w.uid?.let { remember(it) { Apps.uidName(c, it).first } } ?: ""
                    RowItem(name, w.who.take(80), fmtDur(w.ms) + " · ${w.times}회")
                }
            }
        }
        sam?.let { s ->
            if (s.days.isNotEmpty()) {
                SectionTitle("일별 소모 (삼성 기록)")
                Hint("날짜 · 쓴 양 · 화면 켜짐(소모%) · 화면 꺼짐(소모%)")
                s.days.take(10).forEach { d ->
                    val offR = if (d.offMs > 0) d.offPct / (d.offMs / 3_600_000.0) else 0.0
                    RowItem(d.start.take(10), "켜짐 ${fmtDur(d.onMs)} (${f1(d.onPct)}%) · 꺼짐 ${fmtDur(d.offMs)} (${f1(d.offPct)}%, 시간당 ${f1(offR)}%)",
                        "${d.pct}%", if (offR >= 1.6) p.danger else null)
                }
            }
            s.periods.forEach { per ->
                if (per.apps.isEmpty()) return@forEach
                SectionTitle(per.title.replace("Stats since last charge from", "완충 이후").replace("Stats from", "기간").replace(" to ", " ~ "))
                Hint("배터리 ${per.totalPct}% 사용 · 화면 꺼진 동안 ${per.offPct}%")
                val mx = per.apps.maxOf { it.mah }
                per.apps.forEach { a ->
                    val (name, pkg) = remember(a.uid) { Apps.uidName(c, a.uid) }
                    val sub = listOf(a.fg.takeIf { it.isNotBlank() }?.let { "화면 $it" }, a.bg.takeIf { it.isNotBlank() }?.let { "백그라운드 $it" }).filterNotNull().joinToString(" · ").ifEmpty { null }
                    RowItem(name, sub, "${f1(a.mah)} mAh", lead = { AppIcon(pkg, 30.dp) }, frac = (a.mah / mx).toFloat(), onClick = pkg?.let { { open(it) } })
                }
            }
            if (s.anomalies.isNotEmpty()) {
                SectionTitle("삼성이 잡은 이상 앱 (최근 4개월)")
                s.anomalies.groupBy { it.pkg }.entries.sortedByDescending { it.value.size }.take(12).forEach { (pkg, l) ->
                    RowItem(Apps.label(c, pkg), l.map { it.kind }.distinct().joinToString(" · ") + " · 마지막 " + l.first().time.take(10), "${l.size}회",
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
