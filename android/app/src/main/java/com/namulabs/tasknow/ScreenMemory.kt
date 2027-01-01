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
                        KV(tr("사용 중", "In use"), fmtBytes(m.used)); KV(tr("사용 가능", "Available"), fmtBytes(m.avail)); KV(tr("전체", "Total"), fmtBytes(m.total))
                        if (m.low) Text(tr("메모리 부족 상태", "Memory is low"), color = p.danger, fontSize = 13.sp)
                    }
                }
                Spark(hist.toList(), 1f)
                Hint(tr("최근 2분 · 1초마다", "Last 2 minutes · every second"))
            }
        }
        item {
            NowCard(tr("구성", "Breakdown")) {
                if (m.info.isEmpty()) Hint(tr("이 폰은 자세한 메모리 정보를 막아 두었어요.", "This phone blocks detailed memory information."))
                else {
                    KV(tr("여유 (아무도 안 씀)", "Free (not used at all)"), fmtBytes(m.kb("MemFree")))
                    KV(tr("캐시 (바로 비울 수 있음)", "Cache (can be cleared at once)"), fmtBytes(m.kb("Cached") + m.kb("Buffers")))
                    KV(tr("활성 · 비활성", "Active · inactive"), "${fmtBytes(m.kb("Active"))} · ${fmtBytes(m.kb("Inactive"))}")
                    KV(tr("공유 메모리", "Shared memory"), fmtBytes(m.kb("Shmem")))
                    val sw = m.kb("SwapTotal"); if (sw > 0) KV(tr("RAM 확장 (스왑) 사용", "RAM extension (swap) used"), "${fmtBytes(sw - m.kb("SwapFree"))} / ${fmtBytes(sw)}")
                    KV(tr("부족으로 보는 기준", "Counts as low below"), fmtBytes(m.threshold))
                }
                Hint(tr("Android 는 남는 RAM 을 캐시로 채워 앱을 빨리 다시 열어요. 사용률이 높아도 '사용 가능'이 넉넉하면 정상이에요.", "Android fills spare RAM with cache so apps open faster. High use is fine as long as enough is available."))
            }
        }
        item {
            NowCard(tr("메모리 정리", "Memory clean-up"), tr("백그라운드에 남아 있는 앱 프로세스를 끝내요 (홈 · 키보드 · 접근성 · 알림 읽기 앱은 제외)", "Ends app processes left in the background (not the home screen, keyboard, accessibility and notification apps)")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(Prefs.cleanSystem, { Prefs.cleanSystem = it; Prefs.save() }); Text(tr("시스템 앱도 포함", "Include system apps"), color = p.text, fontSize = 14.sp)
                }
                NowButton(if (busy) tr("정리 중…", "Cleaning up…") else tr("지금 정리", "Clean up now"), primary = true, enabled = !busy) {
                    busy = true; Hub.scope.launch { try { res = Mem.clean(c, Prefs.cleanSystem) } finally { busy = false } }
                }
                res?.let { r -> Text(Mem.said(r), color = if (r.allowed) p.accent else p.warn, fontSize = 14.sp) }
                if (res == null && !remember(Hub.tick) { Mem.canClean(c) }) { Hint(Mem.cannot()); BtnRow { ShizukuButton() }; ShizukuNote() }
                Hint(tr("자주 정리하면 앱이 다시 켜지면서 오히려 배터리를 더 쓸 수 있어요. 버벅일 때만 쓰세요.", "Cleaning up often makes apps start again and can use more battery. Use it only when the phone stutters."))
            }
        }
        item {
            NowCard(tr("앱별 메모리 · CPU", "Memory · CPU by app"), if (dumpOk) tr("지금 실행 중인 프로세스 (정밀 분석 권한)", "Processes running now (deep analysis)") else tr("Shizuku 나 PC 로 정밀 분석 권한을 주면 볼 수 있어요", "Allow deep analysis with Shizuku or a PC to see this"),
                trailing = { if (dumpOk) NowButton(tr("새로 고침", "Refresh")) { Hub.procMem = null; Hub.loadProc(c) } }) {
                if (!dumpOk) {
                    Hint(tr("Android 는 일반 앱에 다른 앱의 메모리를 보여 주지 않아요. 배터리 탭의 '정밀 분석' 안내를 따라 한 번만 허용하세요.", "Android does not show normal apps the memory of other apps. Follow “Deep analysis” in the Battery tab once."))
                    BtnRow { ShizukuButton() }
                    ShizukuNote()
                    BtnRow { NowButton(tr("명령 복사", "Copy command")) { c.copyText(ADB_GRANT) }; NowButton(tr("실행 중인 서비스", "Running services")) { c.go(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) } }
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
                        SectionTitle(tr("최근 CPU 사용", "Recent CPU use"))
                        cpu.take(10).forEach { (name, pct) -> RowItem(name.substringAfterLast('/'), right = "${f1(pct)}%") }
                    }
                }
            }
        }
        item {
            NowCard(tr("기기", "Device")) {
                KV(tr("모델", "Model"), "${Build.MANUFACTURER} ${Build.MODEL}"); KV("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
                KV(tr("CPU 코어", "CPU cores"), tr("${Runtime.getRuntime().availableProcessors()}개", "${Runtime.getRuntime().availableProcessors()}")); KV(tr("칩", "Chip"), if (Build.VERSION.SDK_INT >= 31) Build.SOC_MODEL else Build.HARDWARE)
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
            NowCard(tr("테마", "Theme")) {
                Choice(listOf(tr("자동 (시스템)", "Automatic (system)"), tr("심플 라이트", "Simple light"), tr("심플 다크", "Simple dark")), when (Prefs.theme) { "light" -> 1; "dark" -> 2; else -> 0 }) {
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
            NowCard(tr("배터리 기록", "Battery log"), tr("잔량을 주기적으로 적어 화면 켜짐/꺼짐 소모를 계산해요. 기록 자체는 거의 배터리를 안 써요.", "Writes down the level now and then to work out the drain with the screen on and off. The log itself uses almost no battery.")) {
                Choice(listOf(tr("끔", "Off"), tr("15분", "15 min"), tr("30분", "30 min"), tr("1시간", "1 hour")), when (Prefs.sampleMin) { 0 -> 0; 30 -> 2; 60 -> 3; else -> 1 }) {
                    Prefs.sampleMin = intArrayOf(0, 15, 30, 60)[it]; Prefs.save(); SampleJob.schedule(c) }
                var said by remember { mutableStateOf<String?>(null) }; var askClear by remember { mutableStateOf(false) }
                BtnRow {
                    NowButton(tr("기록 내보내기 (CSV)", "Export log (CSV)")) { Hub.scope.launch { said = saveLog(c) } }
                    NowButton(tr("기록 지우기", "Clear log")) { askClear = true }
                }
                said?.let { Hint(it) }
                if (askClear) AlertDialog(onDismissRequest = { askClear = false }, containerColor = p.surface,
                    title = { Text(tr("배터리 기록을 지울까요?", "Clear the battery log?")) },
                    text = { Text(tr("그래프 · 소모 속도 · 충전 기록 · 어젯밤 · 바꾸기 전후가 모두 이 기록으로 만들어져요. 되돌릴 수 없어요.", "The chart, drain speed, charging history, last night and before/after are all made from this log. This can't be undone.")) },
                    dismissButton = { TextButton({ askClear = false }) { Text(tr("취소", "Cancel")) } },
                    confirmButton = { TextButton({ askClear = false; Samples.clear(c); Hub.refreshBattery(c); c.toast(tr("지웠어요", "Cleared")) }) { Text(tr("지우기", "Clear")) } })
            }
        }
        item {
            NowCard(tr("파일 지우기", "Deleting files")) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text(tr("휴지통 사용", "Use the trash"), color = p.text); Hint(tr("끄면 바로 영구 삭제돼요", "If off, files are deleted forever right away")) }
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
            NowCard(tr("권한", "Permissions")) {
                val t = Hub.tick
                KV(tr("사용 정보 접근", "Usage access"), if (remember(t) { Access.usage(c) }) tr("허용됨", "Allowed") else tr("꺼짐", "Off"))
                KV(tr("모든 파일 접근", "All files access"), if (remember(t) { Access.files() }) tr("허용됨", "Allowed") else tr("꺼짐", "Off"))
                KV(tr("정밀 분석 (DUMP)", "Deep analysis (DUMP)"), if (remember(t) { Access.dump(c) }) tr("허용됨", "Allowed") else tr("꺼짐 · Shizuku · PC 로 허용", "Off · allow with Shizuku or a PC"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NowButton(tr("사용 정보", "Usage access")) { c.go(Access.usageIntent()) }; NowButton(tr("파일", "Files")) { c.go(Access.filesIntent()) }
                    NowButton(tr("adb 명령 복사", "Copy adb command")) { c.copyText(ADB_GRANT) }
                    if (!remember(Hub.tick) { Access.dump(c) }) ShizukuButton()
                }
                ShizukuNote()
            }
        }
        item {
            val crash = remember(Hub.tick) { java.io.File(c.filesDir, "last_crash.txt").takeIf { it.exists() }?.readText() }
            val err = Hub.lastError
            if (crash != null || err != null) NowCard(tr("문제 기록", "Problem log"), tr("앱이 튕기거나 백그라운드 작업이 실패한 기록이에요. 복사해서 보내 주시면 원인을 찾을 수 있어요.", "Written when the app crashed or a background task failed. Copy it and send it to us so we can find the cause.")) {
                crash?.let { Text(it.lines().take(6).joinToString("\n"), fontSize = 12.sp, color = LocalPal.current.sub, lineHeight = 16.sp) }
                err?.let { KV(tr("마지막 백그라운드 오류", "Last background error"), it.take(120)) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NowButton(tr("복사", "Copy"), primary = true) { c.copyText(listOfNotNull(crash, err).joinToString("\n\n")) }
                    if (crash != null) NowButton(tr("기록 지우기", "Clear log")) { java.io.File(c.filesDir, "last_crash.txt").delete(); Hub.tick++ }
                }
                Hint(tr("TapCare 는 인터넷 권한이 없어요. 모든 분석은 폰 안에서만 해요.", "TapCare has no internet permission. Everything is worked out on the phone."))
            }
        }
        item {
            NowCard(tr("정보", "About"), "TapCare $ver · NAMU.LABS · MIT") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NowButton(stringResource(R.string.report_btn)) { Report.share(c) }
                    NowButton(tr("웹사이트", "Website")) { c.openUrl(SITE_URL) }; NowButton("GitHub") { c.openUrl(GITHUB_URL) }
                    NowButton(tr("버그 리포트", "Bug report")) {
                        val body = tr("증상:\n\n\n---\nTapCare $ver\n${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n", "What happened:\n\n\n---\nTapCare ${ver}\n${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n") +
                            tr("사용 정보 ${Access.usage(c)} · 파일 ${Access.files()} · DUMP ${Access.dump(c)}", "Usage access ${Access.usage(c)} · files ${Access.files()} · DUMP ${Access.dump(c)}")
                        c.go(Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:$EMAIL?subject=" + android.net.Uri.encode(tr("[TapCare] 버그 리포트", "[TapCare] Bug report")) + "&body=" + android.net.Uri.encode(body))))
                    }
                    NowButton(tr("이메일", "Email")) { c.go(Intent(Intent.ACTION_SENDTO, android.net.Uri.parse("mailto:$EMAIL"))) }
                    NowButton("X") { c.openUrl(X_URL) }; NowButton(tr("후원", "Support us")) { c.openUrl(DONATE_URL) }
                    NowButton(FreeDroidWarn.t("개발자 확인 안내 다시 보기", "Show the developer verification notice")) { FreeDroidWarn.again(c) { warnLook(c) } }
                }
                Hint(FreeDroidWarn.creditText())
            }
        }
    }
}
