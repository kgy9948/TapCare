package com.namulabs.tasknow

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 실험실 › 시스템 튜닝 — Android 설정(Settings.Global)을 바꾸는 실험. 모두 기본 꺼짐.
 * 권한: WRITE_SECURE_SETTINGS (PC 에서 adb 로 한 번, 또는 Shizuku) — 없으면 켤 수 없고 아무것도 바꾸지 않음.
 * 켤 때 경고 창(바꾸는 키 · 값, 생길 수 있는 문제, 되돌리는 법) → 원래 값을 백업(SharedPreferences labbak.<키>) → 바꿈.
 * 끄면 / '모두 되돌리기'면 백업한 원래 값으로 정확히 (원래 없던 값은 지움). 백업 · 복원 규칙은 TuneCore (단위 시험).
 */
object SysTune {
    const val WSS = "android.permission.WRITE_SECURE_SETTINGS"
    val ADB_WSS = "adb shell pm grant $PKG $WSS"
    private const val PFX = "labbak.global."

    /** 시스템 튜닝 실험 하나: 설정 키 lab.<id>, 바꾸는 Global 값들, 최소 Android, 문구 확인 필요 여부 */
    class Tweak(val id: String, val changes: List<Pair<String, String>>, val minSdk: Int, val typed: Boolean,
                val name: Int, val desc: Int, val risk: Int, val after: Int) {
        var on by mutableStateOf(false)
        val supported get() = Build.VERSION.SDK_INT >= minSdk
    }

    val ANIM = Tweak("sysAnim", listOf("window_animation_scale" to "0.5", "transition_animation_scale" to "0.5", "animator_duration_scale" to "0.5"),
        26, false, R.string.lab_anim, R.string.lab_anim_desc, R.string.lab_anim_risk, R.string.lab_after_now)
    val FREEZER = Tweak("sysFreezer", listOf("cached_apps_freezer" to "enabled"),
        30, true, R.string.lab_freezer, R.string.lab_freezer_desc, R.string.lab_freezer_risk, R.string.lab_after_reboot)
    val BLE = Tweak("sysBleScan", listOf("ble_scan_always_enabled" to "0"),
        26, false, R.string.lab_ble, R.string.lab_ble_desc, R.string.lab_ble_risk, R.string.lab_after_now)
    val ALL = listOf(ANIM, FREEZER, BLE)

    private var sp: SharedPreferences? = null
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var backups by mutableIntStateOf(0)   // 남은 백업 수 (모두 되돌리기 버튼 표시)

    fun init(c: Context) {
        val s = c.getSharedPreferences("tasknow", Context.MODE_PRIVATE); sp = s
        ALL.forEach { it.on = s.getBoolean("lab.${it.id}", false) }
        backups = s.all.keys.count { it.startsWith(PFX) }
    }
    private fun saveFlags() { val e = sp?.edit() ?: return; ALL.forEach { e.putBoolean("lab.${it.id}", it.on) }; e.apply() }

    fun hasPerm(c: Context) = c.checkSelfPermission(WSS) == PackageManager.PERMISSION_GRANTED
    private fun shizukuReady(c: Context) = ShizukuGrant.state(c) == ShizukuGrant.State.READY
    fun canTune(c: Context) = hasPerm(c) || shizukuReady(c)

    /** 실제 Android 설정 읽기 · 쓰기: 권한이 있으면 API 로, 막히면 Shizuku 셸(settings 명령)로 */
    private class GlobalIo(val c: Context) : SettingIo {
        private val cr = c.contentResolver
        private fun sh(vararg cmd: String): String {
            val (code, out) = ShizukuGrant.exec(*cmd)
            if (code != 0) throw IllegalStateException("${cmd.joinToString(" ")}: ${out.ifBlank { "code $code" }}".take(200))
            return out
        }
        override fun get(key: String): String? = try { Settings.Global.getString(cr, key) } catch (e: SecurityException) {
            if (!shizukuReady(c)) throw e
            sh("settings", "get", "global", key).trim().takeIf { it != "null" }
        }
        override fun put(key: String, value: String) {
            if (hasPerm(c)) { if (!Settings.Global.putString(cr, key, value)) throw IllegalStateException("put $key") }
            else sh("settings", "put", "global", key, value)
        }
        override fun delete(key: String) {
            if (shizukuReady(c)) sh("settings", "delete", "global", key)
            else if (!Settings.Global.putString(cr, key, null)) throw IllegalStateException("delete $key")
        }
    }
    private class PrefBak(val sp: SharedPreferences) : BackupStore {
        override fun get(key: String) = sp.getString(PFX + key, null)
        override fun set(key: String, raw: String) { sp.edit().putString(PFX + key, raw).commit() }   // 바꾸기 전에 확실히 저장
        override fun remove(key: String) { sp.edit().remove(PFX + key).commit() }
        override fun keys() = sp.all.keys.filter { it.startsWith(PFX) }.map { it.removePrefix(PFX) }.toSet()
    }
    private fun core(c: Context) = TuneCore(GlobalIo(c), PrefBak(c.getSharedPreferences("tasknow", Context.MODE_PRIVATE)))
    private fun countBackups(c: Context) { backups = c.getSharedPreferences("tasknow", Context.MODE_PRIVATE).all.keys.count { it.startsWith(PFX) } }

    /** 경고 창에 보일 지금 값 (읽지 못하면 "?") */
    fun current(c: Context, t: Tweak): List<Triple<String, String, String>> = t.changes.map { (k, v) ->
        Triple(k, runCatching { GlobalIo(c).get(k) ?: c.getString(R.string.lab_val_default) }.getOrDefault("?"), v)
    }

    fun restoreCommand(c: Context) = core(c).restoreCommand()

    suspend fun turnOn(c: Context, t: Tweak): Boolean = withContext(Dispatchers.IO) {
        val r = runCatching { core(c).apply(t.changes) }
        withContext(Dispatchers.Main) {
            if (r.isSuccess) { t.on = true; saveFlags(); message = null }
            else message = c.getString(R.string.lab_sys_fail, (r.exceptionOrNull()?.message ?: "?").take(160))
            countBackups(c)
        }
        r.isSuccess
    }

    suspend fun turnOff(c: Context, t: Tweak): Boolean = withContext(Dispatchers.IO) {
        val failed = core(c).restore(t.changes.map { it.first })
        withContext(Dispatchers.Main) {
            if (failed.isEmpty()) { t.on = false; saveFlags(); message = null }
            else message = c.getString(R.string.lab_restore_fail, failed.joinToString(", "))
            countBackups(c)
        }
        failed.isEmpty()
    }

    /** 실험실 › 모두 되돌리기: 백업이 있는 값을 모두 원래대로 + 시스템 튜닝 실험 모두 끔 */
    suspend fun restoreAll(c: Context): List<String> = withContext(Dispatchers.IO) {
        val failed = core(c).restoreAll()
        withContext(Dispatchers.Main) {
            ALL.forEach { t -> if (t.changes.none { it.first in failed }) t.on = false }
            saveFlags(); countBackups(c)
            message = if (failed.isEmpty()) c.getString(R.string.lab_restored) else c.getString(R.string.lab_restore_fail, failed.joinToString(", "))
        }
        failed
    }

    /** Shizuku 로 WRITE_SECURE_SETTINGS 를 한 번 허용 (앱을 지울 때까지 유지) */
    fun grantWithShizuku(c: Context) {
        ShizukuGrant.run(c) { ctx ->
            ShizukuGrant.busy = true
            kotlinx.coroutines.CoroutineScope(Dispatchers.Main).launch {
                val (code, out) = withContext(Dispatchers.IO) { ShizukuGrant.exec("pm", "grant", ctx.packageName, WSS) }
                ShizukuGrant.busy = false
                message = if (code == 0 && hasPerm(ctx)) ctx.getString(R.string.lab_perm_ok) else ctx.getString(R.string.lab_sys_fail, out.ifBlank { "code $code" }.take(160))
                Hub.tick++
            }
        }
    }
}

// =================== 설정 › 실험실 › 시스템 튜닝 ===================
@Composable
fun SysTuneSection(onRow: @Composable (String, String, Boolean, (Boolean) -> Unit) -> Unit) {
    val c = LocalContext.current; val p = LocalPal.current
    val scope = rememberCoroutineScope()
    val t = Hub.tick
    val can = remember(t, ShizukuGrant.busy, SysTune.busy) { SysTune.canTune(c) }
    var ask by remember { mutableStateOf<SysTune.Tweak?>(null) }
    var needPerm by remember { mutableStateOf(false) }
    var undoAll by remember { mutableStateOf(false) }

    Spacer(Modifier.height(4.dp))
    Text(stringResource(R.string.lab_sys_title), color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    Text(stringResource(R.string.lab_sys_warn), color = p.danger, fontSize = 13.sp, lineHeight = 18.sp,
        modifier = Modifier.fillMaxWidth().clip(CtlShape).background(p.danger.copy(alpha = 0.10f)).padding(10.dp))
    KV(stringResource(R.string.lab_perm), stringResource(if (can) R.string.lab_perm_yes else R.string.lab_perm_no))
    for (tw in SysTune.ALL) {
        val name = stringResource(tw.name)
        val desc = stringResource(tw.desc) + if (!tw.supported) " · " + stringResource(R.string.lab_unsupported) else ""
        onRow(name, desc, tw.on) { want ->
            if (SysTune.busy) Unit
            else if (want) { if (!tw.supported) c.toast(c.getString(R.string.lab_unsupported)) else if (!SysTune.canTune(c)) needPerm = true else ask = tw }
            else scope.launch { SysTune.busy = true; SysTune.turnOff(c, tw); SysTune.busy = false }
        }
    }
    SysTune.message?.let { Text(it, color = p.warn, fontSize = 12.5.sp, lineHeight = 17.sp) }
    BtnRow {
        NowButton(stringResource(R.string.lab_undo_all), primary = SysTune.backups > 0, enabled = !SysTune.busy) { undoAll = true }
        if (SysTune.backups > 0) { val cmd = SysTune.restoreCommand(c); NowButton(stringResource(R.string.lab_copy_undo)) { cmd?.let { c.copyText(it) } } }
        if (!can) NowButton(stringResource(R.string.lab_perm_how)) { needPerm = true }
    }
    Hint(stringResource(R.string.lab_sys_note))

    // 권한 안내: PC adb 명령 또는 Shizuku
    if (needPerm) AlertDialog(onDismissRequest = { needPerm = false }, containerColor = p.surface,
        title = { Text(stringResource(R.string.lab_perm_title)) },
        text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.lab_perm_body), fontSize = 14.sp, lineHeight = 19.sp)
            Text(SysTune.ADB_WSS, fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = p.text,
                modifier = Modifier.fillMaxWidth().clip(CtlShape).background(p.surface2).padding(8.dp))
            ShizukuGrant.message?.let { Hint(it) }
        } },
        confirmButton = { TextButton({ c.copyText(SysTune.ADB_WSS) }) { Text(stringResource(R.string.lab_copy_cmd)) } },
        dismissButton = { Row {
            TextButton({ SysTune.grantWithShizuku(c) }, enabled = !ShizukuGrant.busy) { Text(stringResource(R.string.lab_perm_shizuku)) }
            TextButton({ needPerm = false }) { Text(stringResource(R.string.lab_close)) }
        } })

    // 켤 때 경고: 바꾸는 키 · 지금 값 → 새 값, 생길 수 있는 문제, 되돌리는 법. 위험이 큰 것은 문구 입력
    ask?.let { tw ->
        val cur by produceState<List<Triple<String, String, String>>?>(null, tw) { value = withContext(Dispatchers.IO) { SysTune.current(c, tw) } }
        var typed by remember(tw) { mutableStateOf("") }
        val word = stringResource(R.string.lab_type_word)
        val unreadable = cur?.any { it.second == "?" } == true
        val ok = cur != null && !unreadable && (!tw.typed || typed.trim().equals(word, ignoreCase = true)) && !SysTune.busy
        AlertDialog(onDismissRequest = { ask = null }, containerColor = p.surface,
            title = { Text("⚠ " + stringResource(tw.name)) },
            text = { Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.lab_will_change), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text((cur ?: emptyList()).joinToString("\n") { (k, now, v) -> "Settings.Global $k\n   $now → $v" }.ifEmpty { "…" },
                    fontFamily = FontFamily.Monospace, fontSize = 12.sp, color = p.text,
                    modifier = Modifier.fillMaxWidth().clip(CtlShape).background(p.surface2).padding(8.dp))
                if (unreadable) Text(stringResource(R.string.lab_unreadable), color = p.danger, fontSize = 13.sp)
                Text(stringResource(R.string.lab_risks), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(stringResource(tw.risk), fontSize = 13.5.sp, lineHeight = 19.sp)
                Text(stringResource(tw.after), fontSize = 13.5.sp, lineHeight = 19.sp)
                Text(stringResource(R.string.lab_how_undo), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(stringResource(R.string.lab_undo_body), fontSize = 13.5.sp, lineHeight = 19.sp)
                if (tw.typed) {
                    Text(stringResource(R.string.lab_type_prompt, word), color = p.danger, fontSize = 13.5.sp)
                    OutlinedTextField(typed, { typed = it }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            } },
            confirmButton = { TextButton({
                scope.launch { SysTune.busy = true; SysTune.turnOn(c, tw); SysTune.busy = false; ask = null }
            }, enabled = ok) { Text(stringResource(R.string.lab_understood_on)) } },
            dismissButton = { TextButton({ ask = null }) { Text(stringResource(R.string.lab_cancel)) } })
    }

    if (undoAll) AlertDialog(onDismissRequest = { undoAll = false }, containerColor = p.surface,
        title = { Text(stringResource(R.string.lab_undo_all)) },
        text = { Text(stringResource(R.string.lab_undo_all_body), fontSize = 14.sp, lineHeight = 19.sp) },
        confirmButton = { TextButton({
            undoAll = false
            scope.launch { SysTune.busy = true; SysTune.restoreAll(c); Labs.allOff(c); SysTune.busy = false }
        }) { Text(stringResource(R.string.lab_undo_all_go)) } },
        dismissButton = { TextButton({ undoAll = false }) { Text(stringResource(R.string.lab_cancel)) } })
}
