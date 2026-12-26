package com.namulabs.tasknow

import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MemoryScreen() {
    val c = LocalContext.current; val p = LocalPal.current
    var m by remember { mutableStateOf(Mem.read(c)) }
    val hist = remember { mutableStateListOf<Float>() }
    LaunchedEffect(Unit) { while (true) { m = Mem.read(c); hist += m.used.toFloat() / m.total; if (hist.size > 120) hist.removeAt(0); delay(1000) } }
    var busy by remember { mutableStateOf(false) }
    var res by remember { mutableStateOf<Mem.CleanResult?>(null) }
    var sheet by remember { mutableStateOf<String?>(null) }
    val dumpOk = remember(Hub.tick) { Access.dump(c) }
    LaunchedEffect(dumpOk) { if (dumpOk && Hub.procMem == null) Hub.loadProc(c) }
    Page {
        item {
            NowCard("RAM") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val fr = m.used.toFloat() / m.total
                    Ring(fr, color = if (fr > 0.9f) p.danger else if (fr > 0.8f) p.warn else p.accent) { Text("${(fr * 100).toInt()}%", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = p.text) }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        KV("사용 중", fmtBytes(m.used)); KV("사용 가능", fmtBytes(m.avail)); KV("전체", fmtBytes(m.total))
                        if (m.low) Text("메모리 부족 상태", color = p.danger, fontSize = 13.sp)
                    }
                }
                Spark(hist.toList(), 1f)
                Hint("최근 2분 · 1초마다")
            }
        }
        item {
            NowCard("구성") {
                if (m.info.isEmpty()) Hint("이 폰은 자세한 메모리 정보를 막아 두었어요.")
                else {
                    KV("여유 (아무도 안 씀)", fmtBytes(m.kb("MemFree")))
                    KV("캐시 (바로 비울 수 있음)", fmtBytes(m.kb("Cached") + m.kb("Buffers")))
                    KV("활성 · 비활성", "${fmtBytes(m.kb("Active"))} · ${fmtBytes(m.kb("Inactive"))}")
                    KV("공유 메모리", fmtBytes(m.kb("Shmem")))
                    val sw = m.kb("SwapTotal"); if (sw > 0) KV("RAM 확장 (스왑) 사용", "${fmtBytes(sw - m.kb("SwapFree"))} / ${fmtBytes(sw)}")
                    KV("부족으로 보는 기준", fmtBytes(m.threshold))
                }
                Hint("Android 는 남는 RAM 을 캐시로 채워 앱을 빨리 다시 열어요. 사용률이 높아도 '사용 가능'이 넉넉하면 정상이에요.")
            }
        }
        item {
            NowCard("메모리 정리", "백그라운드에 남아 있는 앱 프로세스를 끝내요 (홈 · 키보드 · 접근성 · 알림 읽기 앱은 제외)") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(Prefs.cleanSystem, { Prefs.cleanSystem = it; Prefs.save() }); Text("시스템 앱도 포함", color = p.text, fontSize = 14.sp)
                }
                NowButton(if (busy) "정리 중…" else "지금 정리", primary = true, enabled = !busy) {
                    busy = true; Hub.scope.launch { res = Mem.clean(c, Prefs.cleanSystem); busy = false }
                }
                res?.let { r -> Text("앱 ${r.count}개 정리 · ${fmtBytes(r.freed)} 확보 (${fmtBytes(r.before)} → ${fmtBytes(r.after)})", color = p.accent, fontSize = 14.sp) }
                Hint("자주 정리하면 앱이 다시 켜지면서 오히려 배터리를 더 쓸 수 있어요. 버벅일 때만 쓰세요.")
            }
        }
        item {
            NowCard("앱별 메모리 · CPU", if (dumpOk) "지금 실행 중인 프로세스 (정밀 분석 권한)" else "Shizuku 나 PC 로 정밀 분석 권한을 주면 볼 수 있어요",
                trailing = { if (dumpOk) NowButton("새로 고침") { Hub.procMem = null; Hub.loadProc(c) } }) {
                if (!dumpOk) {
                    Hint("Android 는 일반 앱에 다른 앱의 메모리를 보여 주지 않아요. 배터리 탭의 '정밀 분석' 안내를 따라 한 번만 허용하세요.")
                    BtnRow { ShizukuButton() }
                    ShizukuNote()
                    BtnRow { NowButton("명령 복사") { c.copyText(ADB_GRANT) }; NowButton("실행 중인 서비스") { c.go(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) } }
                } else {
                    val pm = Hub.procMem
                    if (pm == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                    else {
                        val mx = pm.firstOrNull()?.second ?: 1
                        pm.take(20).forEach { (name, kb, _) ->
                            val pkg = name.substringBefore(':')
                            RowItem(Apps.label(c, pkg), name, fmtBytes(kb * 1024), lead = { AppIcon(pkg, 30.dp) }, frac = kb.toFloat() / mx) { sheet = pkg }
                        }
                    }
                    Hub.procCpu?.takeIf { it.isNotEmpty() }?.let { cpu ->
                        SectionTitle("최근 CPU 사용")
                        cpu.take(10).forEach { (name, pct) -> RowItem(name.substringAfterLast('/'), right = "${f1(pct)}%") }
                    }
                }
            }
        }
        item {
            NowCard("기기") {
                KV("모델", "${Build.MANUFACTURER} ${Build.MODEL}"); KV("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                KV("CPU 코어", "${Runtime.getRuntime().availableProcessors()}개"); KV("칩", if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else Build.HARDWARE)
            }
        }
    }
    sheet?.let { AppSheet(it) { sheet = null } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen() {
    val c = LocalContext.current; val p = LocalPal.current
    val ver = remember { try { c.packageManager.getPackageInfo(c.packageName, 0).versionName } catch (_: Exception) { "" } }
    Page {
        item {
            NowCard("테마") {
                Choice(listOf("자동 (시스템)", "심플 라이트", "심플 다크"), when (Prefs.theme) { "light" -> 1; "dark" -> 2; else -> 0 }) {
                    Prefs.theme = arrayOf("auto", "light", "dark")[it]; Prefs.save() }
                var boot by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(NowBoot.wanted(c)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.boot_anim), Modifier.weight(1f), color = p.text)
                    Switch(boot, { boot = it; NowBoot.setWanted(c, it) })
                }
            }
        }
        item { LangCard() }
        item { SetupAgainCard() }
        item {
            NowCard("배터리 기록", "잔량을 주기적으로 적어 화면 켜짐/꺼짐 소모를 계산해요. 기록 자체는 거의 배터리를 안 써요.") {
                Choice(listOf("끔", "15분", "30분", "1시간"), when (Prefs.sampleMin) { 0 -> 0; 30 -> 2; 60 -> 3; else -> 1 }) {
                    Prefs.sampleMin = intArrayOf(0, 15, 30, 60)[it]; Prefs.save(); SampleJob.schedule(c) }
                NowButton("기록 지우기") { Samples.clear(c); Hub.refreshBattery(c); c.toast("지웠어요") }
            }
        }
        item {
            NowCard("파일 지우기") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("휴지통 사용", color = p.text); Hint("끄면 바로 영구 삭제돼요") }
                    Switch(Prefs.useTrash, { Prefs.useTrash = it; Prefs.save() })
                }
            }
        }
        item {
            NowCard(stringResource(R.string.widget_title), stringResource(R.string.widget_sub)) {
                val has = remember(Hub.tick) { Widget.has(c) }
                if (has) Hint(stringResource(R.string.widget_added))
                else { val un = stringResource(R.string.widget_unsupported); NowButton(stringResource(R.string.widget_add), primary = true) { if (!Widget.requestPin(c)) c.toast(un) } }
            }
        }
        item { LabsCard() }
        item {
            NowCard("권한") {
                val t = Hub.tick
                KV("사용 정보 접근", if (remember(t) { Access.usage(c) }) "허용됨" else "꺼짐")
                KV("모든 파일 접근", if (remember(t) { Access.files() }) "허용됨" else "꺼짐")
                KV("정밀 분석 (DUMP)", if (remember(t) { Access.dump(c) }) "허용됨" else "꺼짐 · Shizuku · PC 로 허용")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NowButton("사용 정보") { c.go(Access.usageIntent()) }; NowButton("파일") { c.go(Access.filesIntent()) }
                    NowButton("adb 명령 복사") { c.copyText(ADB_GRANT) }
                    if (!remember(Hub.tick) { Access.dump(c) }) ShizukuButton()
                }
                ShizukuNote()
            }
        }
        item {
            val crash = remember(Hub.tick) { java.io.File(c.filesDir, "last_crash.txt").takeIf { it.exists() }?.readText() }
            val err = Hub.lastError
            if (crash != null || err != null) NowCard("문제 기록", "앱이 튕기거나 백그라운드 작업이 실패한 기록이에요. 복사해서 보내 주시면 원인을 찾을 수 있어요.") {
                crash?.let { Text(it.lines().take(6).joinToString("\n"), fontSize = 12.sp, color = LocalPal.current.sub, lineHeight = 16.sp) }
                err?.let { KV("마지막 백그라운드 오류", it.take(120)) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NowButton("복사", primary = true) { c.copyText(listOfNotNull(crash, err).joinToString("\n\n")) }
                    if (crash != null) NowButton("기록 지우기") { java.io.File(c.filesDir, "last_crash.txt").delete(); Hub.tick++ }
                }
                Hint("TapCare 는 인터넷 권한이 없어요. 모든 분석은 폰 안에서만 해요.")
            }
        }
        item {
            NowCard("정보", "TapCare $ver · NAMU.LABS · MIT") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NowButton(stringResource(R.string.report_btn)) { Report.share(c) }
                    NowButton("웹사이트") { c.openUrl(SITE_URL) }; NowButton("GitHub") { c.openUrl(GITHUB_URL) }
                    NowButton("버그 리포트") {
                        val body = "증상:\n\n\n---\nTapCare $ver\n${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
                            "사용 정보 ${Access.usage(c)} · 파일 ${Access.files()} · DUMP ${Access.dump(c)}"
                        c.go(Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:$EMAIL?subject=" + android.net.Uri.encode("[TapCare] 버그 리포트") + "&body=" + android.net.Uri.encode(body))))
                    }
                    NowButton("이메일") { c.go(Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:$EMAIL"))) }
                    NowButton("X") { c.openUrl(X_URL) }; NowButton("후원") { c.openUrl(DONATE_URL) }
                    NowButton(FreeDroidWarn.t("개발자 확인 안내 다시 보기", "Show the developer verification notice")) { FreeDroidWarn.again(c) { warnLook(c) } }
                }
                Hint(FreeDroidWarn.creditText())
            }
        }
    }
}
