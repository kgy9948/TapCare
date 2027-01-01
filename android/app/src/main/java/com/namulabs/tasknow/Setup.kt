package com.namulabs.tasknow

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/**
 * 앱 언어: auto(폰 언어) · ko · en. SharedPreferences "tasknow" 의 lang.
 * 화면(MainActivity)과 실험실 알림(LabService)의 attachBaseContext 에서 감싼다. 바꾸면 화면을 다시 만든다.
 */
object Lang {
    val CODES = arrayOf("auto", "ko", "en")
    fun get(c: Context): String = c.getSharedPreferences("tasknow", Context.MODE_PRIVATE).getString("lang", "auto") ?: "auto"
    fun wrap(base: Context): Context {
        val l = runCatching { get(base) }.getOrDefault("auto")
        if (l == "auto") return base
        val cfg = Configuration(base.resources.configuration); val loc = Locale(l)
        Locale.setDefault(loc); cfg.setLocale(loc)
        return base.createConfigurationContext(cfg)
    }
    fun set(c: Context, l: String) {
        if (l == get(c)) return
        c.getSharedPreferences("tasknow", Context.MODE_PRIVATE).edit().putString("lang", l).commit()
        if (l == "auto") Locale.setDefault(Configuration(android.content.res.Resources.getSystem().configuration).locales[0])
        Say.init(c); Hub.forgetTexts()
        c.findActivity()?.recreate()
    }
}

fun Context.findActivity(): Activity? { var x: Context? = this; while (x is ContextWrapper) { if (x is Activity) return x; x = x.baseContext }; return null }

/**
 * 첫 실행 설정 마법사. 완료 표시는 SharedPreferences "tasknow" 의 setup.done (업데이트해도 남음).
 * 마법사가 화면에 뜨는 순간 '본 것'으로 표시 → 중간에 닫아도 다시 뜨지 않음. 설정 › '처음 설정 다시'로 언제든 다시.
 * 마법사는 지금 값을 보여 줄 뿐 — 아무것도 안 고르면 동작이 바뀌지 않음.
 */
object Setup {
    private var sp: SharedPreferences? = null
    var show by mutableStateOf(false)
    fun init(c: Context) {
        val s = c.getSharedPreferences("tasknow", Context.MODE_PRIVATE); sp = s
        show = !s.getBoolean("setup.done", false)
    }
    fun markSeen() { sp?.edit()?.putBoolean("setup.done", true)?.apply() }
    fun reopen() { show = true }
}

private const val STEPS = 5

@Composable
fun SetupWizard(onClose: () -> Unit) {
    val c = LocalContext.current; val p = LocalPal.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { Setup.markSeen() }
    BackHandler { if (step > 0) step-- else onClose() }
    val titles = listOf(R.string.setup_s1, R.string.setup_s2, R.string.setup_s3, R.string.setup_s4, R.string.setup_s5)
    Column(Modifier.fillMaxSize().background(p.window).systemBarsPadding()) {
        // 위: 단계 표시 · 건너뛰기
        Row(Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.setup_step, step + 1, STEPS), color = p.sub, fontSize = 13.sp)
                Text(stringResource(titles[step]), color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            }
            if (step < STEPS - 1) TextButton(onClose) { Text(stringResource(R.string.setup_skip_all)) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(STEPS) { i -> Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp)).background(if (i <= step) p.accent else p.surface2)) }
        }
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), contentPadding = PaddingValues(14.dp, 6.dp, 14.dp, 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when (step) {
                0 -> { item { StepLook() } }
                1 -> { item { Hint(stringResource(R.string.setup_perm_intro)) }; item { PermUsage() }; item { PermDeep() }; item { PermFiles() }; item { PermNotif() } }
                2 -> { item { StepOptions() } }
                3 -> { item { Hint(stringResource(R.string.setup_labs_intro)) }; item { LabsCard() } }
                else -> { item { StepDone() } }
            }
        }
        // 아래: 이전 · 다음(건너뛰기) · 시작하기
        Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (step > 0) NowButton(stringResource(R.string.setup_back)) { step-- }
            Spacer(Modifier.weight(1f))
            if (step < STEPS - 1) {
                TextButton({ step++ }) { Text(stringResource(R.string.setup_skip_step)) }
                Spacer(Modifier.width(6.dp))
                NowButton(stringResource(R.string.setup_next), primary = true) { step++ }
            } else NowButton(stringResource(R.string.setup_start), primary = true) { onClose() }
        }
    }
}

// ① 모양: 테마 · 언어
@Composable
private fun StepLook() = Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
    NowCard(stringResource(R.string.setup_theme)) {
        Choice(listOf(stringResource(R.string.setup_theme_auto), stringResource(R.string.setup_theme_light), stringResource(R.string.setup_theme_dark)),
            when (Prefs.theme) { "light" -> 1; "dark" -> 2; else -> 0 }) { Prefs.theme = arrayOf("auto", "light", "dark")[it]; Prefs.save() }
    }
    LangCard()
}

/** 언어 고르기 (마법사 · 설정 공용) */
@Composable
fun LangCard() {
    val c = LocalContext.current
    val cur = remember { Lang.get(c) }
    NowCard(stringResource(R.string.setup_lang), stringResource(R.string.setup_lang_sub)) {
        Choice(listOf(stringResource(R.string.setup_lang_auto), "한국어", "English"), Lang.CODES.indexOf(cur).coerceAtLeast(0)) { Lang.set(c, Lang.CODES[it]) }
    }
}

// ② 권한
@Composable
private fun PermState(ok: Boolean) {
    val p = LocalPal.current
    Pill(stringResource(if (ok) R.string.setup_granted else R.string.setup_not_granted), if (ok) p.ok else p.sub)
}

@Composable
private fun PermUsage() {
    val c = LocalContext.current; val t = Hub.tick
    val ok = remember(t) { Access.usage(c) }
    NowCard(stringResource(R.string.setup_p_usage), stringResource(R.string.setup_p_usage_why), trailing = { PermState(ok) }) {
        if (!ok) NowButton(stringResource(R.string.setup_allow), primary = true) { c.go(Access.usageIntent()) }
    }
}

@Composable
private fun PermDeep() {
    val c = LocalContext.current; val p = LocalPal.current; val t = Hub.tick
    val ok = remember(t) { Access.dump(c) }
    NowCard(stringResource(R.string.setup_p_deep), stringResource(R.string.setup_p_deep_why), trailing = { PermState(ok) }) {
        if (!ok) {
            Hint(stringResource(R.string.setup_p_deep_how))
            val st = remember(t, ShizukuGrant.busy) { ShizukuGrant.state(c) }
            val label = when (st) {
                ShizukuGrant.State.NOT_INSTALLED -> R.string.setup_shizuku_get
                ShizukuGrant.State.NOT_RUNNING -> R.string.setup_shizuku_open
                else -> if (ShizukuGrant.busy) R.string.setup_shizuku_busy else R.string.setup_shizuku_allow
            }
            BtnRow {
                NowButton(stringResource(label), primary = st == ShizukuGrant.State.READY || st == ShizukuGrant.State.NEED_PERMISSION, enabled = !ShizukuGrant.busy) { ShizukuGrant.run(c) }
                NowButton(stringResource(R.string.setup_copy_adb)) { c.copyText(ADB_GRANT) }
            }
            Text(ADB_GRANT, fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = p.sub,
                modifier = Modifier.fillMaxWidth().clip(CtlShape).background(p.surface2).padding(8.dp))
            ShizukuGrant.message?.let { Hint(it) }
        }
    }
}

@Composable
private fun PermFiles() {
    val c = LocalContext.current; val t = Hub.tick
    val ok = remember(t) { Access.files() }
    NowCard(stringResource(R.string.setup_p_files), stringResource(R.string.setup_p_files_why), trailing = { PermState(ok) }) {
        if (!ok) NowButton(stringResource(R.string.setup_allow)) { c.go(Access.filesIntent()) }
    }
}

@Composable
private fun PermNotif() {
    if (Build.VERSION.SDK_INT < 33) return
    val c = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val ok = remember(Hub.tick, tick) { c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED }
    val req = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { tick++ }
    NowCard(stringResource(R.string.setup_p_notif), stringResource(R.string.setup_p_notif_why), trailing = { PermState(ok) }) {
        if (!ok) NowButton(stringResource(R.string.setup_allow)) { req.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }
}

// ③ 핵심 옵션
@Composable
private fun StepOptions() {
    val c = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NowCard(stringResource(R.string.setup_o_record), stringResource(R.string.setup_o_record_sub)) {
            Choice(listOf(stringResource(R.string.setup_off), stringResource(R.string.setup_min, 15), stringResource(R.string.setup_min, 30), stringResource(R.string.setup_hour1)),
                when (Prefs.sampleMin) { 0 -> 0; 30 -> 2; 60 -> 3; else -> 1 }) { Prefs.sampleMin = intArrayOf(0, 15, 30, 60)[it]; Prefs.save(); SampleJob.schedule(c) }
        }
        NowCard(stringResource(R.string.setup_o_clean)) {
            SwitchRow(stringResource(R.string.setup_o_trash), stringResource(R.string.setup_o_trash_sub), Prefs.useTrash) { Prefs.useTrash = it; Prefs.save() }
            SwitchRow(stringResource(R.string.setup_o_sys), stringResource(R.string.setup_o_sys_sub), Prefs.cleanSystem) { Prefs.cleanSystem = it; Prefs.save() }
        }
        NowCard(stringResource(R.string.widget_title), stringResource(R.string.widget_sub)) {
            val has = remember(Hub.tick) { Widget.has(c) }
            if (has) Hint(stringResource(R.string.widget_added))
            else { val un = stringResource(R.string.widget_unsupported); NowButton(stringResource(R.string.widget_add)) { if (!Widget.requestPin(c)) c.toast(un) } }
        }
        Hint(stringResource(R.string.setup_o_note))
    }
}

@Composable
private fun SwitchRow(name: String, desc: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) { Text(name, color = p.text, fontSize = 14.5.sp); Hint(desc) }
        Switch(on, onChange)
    }
}

// ⑤ 끝: 요약
@Composable
private fun StepDone() {
    val c = LocalContext.current; val t = Hub.tick
    val yes = stringResource(R.string.setup_granted); val no = stringResource(R.string.setup_not_granted)
    val labsOn = listOf(Labs.liveNotif, Labs.chargeAlarm, Labs.heatAlert, Labs.autoClean, Labs.standby).count { it } + SysTune.ALL.count { it.on }
    NowCard(stringResource(R.string.setup_summary)) {
        KV(stringResource(R.string.setup_theme), stringResource(when (Prefs.theme) { "light" -> R.string.setup_theme_light; "dark" -> R.string.setup_theme_dark; else -> R.string.setup_theme_auto }))
        KV(stringResource(R.string.setup_lang), when (remember { Lang.get(c) }) { "ko" -> "한국어"; "en" -> "English"; else -> stringResource(R.string.setup_lang_auto) })
        KV(stringResource(R.string.setup_p_usage), if (remember(t) { Access.usage(c) }) yes else no)
        KV(stringResource(R.string.setup_p_deep), if (remember(t) { Access.dump(c) }) yes else no)
        KV(stringResource(R.string.setup_p_files), if (remember(t) { Access.files() }) yes else no)
        KV(stringResource(R.string.setup_o_record), if (Prefs.sampleMin == 0) stringResource(R.string.setup_off) else if (Prefs.sampleMin == 60) stringResource(R.string.setup_hour1) else stringResource(R.string.setup_min, Prefs.sampleMin))
        KV(stringResource(R.string.setup_o_trash), if (Prefs.useTrash) "ON" else "OFF")
        KV(stringResource(R.string.labs_title), stringResource(R.string.setup_labs_on, labsOn))
        Spacer(Modifier.height(4.dp))
        Hint(stringResource(R.string.setup_done_note))
    }
}

/** 설정 › 처음 설정 다시 */
@Composable
fun SetupAgainCard() {
    NowCard(stringResource(R.string.setup_again), stringResource(R.string.setup_again_sub)) {
        NowButton(stringResource(R.string.setup_again_btn)) { Setup.reopen() }
    }
}
