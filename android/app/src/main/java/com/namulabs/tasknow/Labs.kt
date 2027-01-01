package com.namulabs.tasknow

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * 실험실 — 기본 꺼짐. 설정 키는 lab.<이름> (SharedPreferences "tasknow").
 * 하나라도 켜면 LabService(상주 알림)가 돌고, 모두 끄면 멈춤 → 꺼져 있을 땐 앱 동작에 영향 없음.
 */
object Labs {
    private var sp: SharedPreferences? = null
    var liveNotif by mutableStateOf(false)      // lab.liveNotif   실시간 배터리 알림
    var chargeAlarm by mutableStateOf(false)    // lab.chargeAlarm 충전 한도 알림
    var chargeLimit by mutableIntStateOf(80)    // lab.chargeLimit
    var heatAlert by mutableStateOf(false)      // lab.heatAlert   발열 경고
    var autoClean by mutableStateOf(false)      // lab.autoClean   화면 끄면 메모리 정리
    var standby by mutableStateOf(false)        // lab.standby     화면 켜면 꺼져 있던 동안 소모 알림
    var planner by mutableStateOf(false)        // lab.planner     그때까지 버틸까 (계산만 · 상주 서비스 없음)
    const val HEAT_C = 42f

    fun init(c: Context) {
        val s = c.getSharedPreferences("tasknow", Context.MODE_PRIVATE); sp = s
        liveNotif = s.getBoolean("lab.liveNotif", false); chargeAlarm = s.getBoolean("lab.chargeAlarm", false)
        chargeLimit = s.getInt("lab.chargeLimit", 80); heatAlert = s.getBoolean("lab.heatAlert", false); autoClean = s.getBoolean("lab.autoClean", false)
        standby = s.getBoolean("lab.standby", false); planner = s.getBoolean("lab.planner", false)
        SysTune.init(c)
    }
    fun save() { sp?.edit()?.putBoolean("lab.liveNotif", liveNotif)?.putBoolean("lab.chargeAlarm", chargeAlarm)?.putInt("lab.chargeLimit", chargeLimit)
        ?.putBoolean("lab.heatAlert", heatAlert)?.putBoolean("lab.autoClean", autoClean)?.putBoolean("lab.standby", standby)?.putBoolean("lab.planner", planner)?.apply() }
    val needService get() = liveNotif || chargeAlarm || heatAlert || autoClean || standby
    /** 실험실 › 모두 되돌리기: 시스템을 건드리지 않는 실험도 모두 끔 (상주 서비스 멈춤) */
    fun allOff(c: Context) { liveNotif = false; chargeAlarm = false; heatAlert = false; autoClean = false; standby = false; planner = false; save(); sync(c) }

    /** 켠 기능이 있으면 서비스 시작, 없으면 멈춤. 백그라운드에서 시작이 막히면(Android 12+) 다음에 앱을 열 때 다시 */
    fun sync(c: Context) {
        val i = Intent(c, LabService::class.java)
        try { if (needService) ContextCompat.startForegroundService(c, i) else c.stopService(i) }
        catch (e: Throwable) { android.util.Log.w("TapCare", "lab service sync failed", e) }
    }
}

class LabService : Service() {
    override fun attachBaseContext(base: Context) { super.attachBaseContext(Lang.wrap(base)); Say.init(base) }
    private var lastText = ""; private var lastNotif = 0L
    private var chargeSent = false; private var heatSent = false; private var lastClean = 0L
    private var offAt = 0L; private var offPct = -1f
    private val rx = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            try { when (i.action) { Intent.ACTION_BATTERY_CHANGED -> onBattery(); Intent.ACTION_SCREEN_OFF -> onScreenOff(); Intent.ACTION_SCREEN_ON -> onScreenOn() } }
            catch (e: Throwable) { android.util.Log.e("TapCare", "lab receiver failed", e); Hub.lastError = "lab: $e".take(300) }
        }
    }
    private val nm get() = getSystemService(NotificationManager::class.java)

    override fun onBind(i: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CH_LIVE, getString(R.string.ch_live), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) })
            nm.createNotificationChannel(NotificationChannel(CH_ALERT, getString(R.string.ch_alert), NotificationManager.IMPORTANCE_HIGH))
        }
        ServiceCompat.startForeground(this, NID, build(Bat.read(this)),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        ContextCompat.registerReceiver(this, rx, IntentFilter().apply { addAction(Intent.ACTION_BATTERY_CHANGED); addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON) },
            ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Labs.needService) { stopSelf(); return START_NOT_STICKY }
        lastText = ""; runCatching { onBattery() }
        return START_STICKY
    }

    override fun onDestroy() { runCatching { unregisterReceiver(rx) }; super.onDestroy() }

    private fun openApp() = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun build(b: BatNow): android.app.Notification {
        val n = NotificationCompat.Builder(this, CH_LIVE).setSmallIcon(R.drawable.ic_stat).setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW).setContentIntent(openApp()).setShowWhen(false)
        if (Labs.liveNotif) {
            n.setContentTitle(getString(R.string.live_title, b.pct.toInt(), getString(if (b.charging) R.string.live_charging else R.string.live_discharging)))
            n.setContentText(getString(R.string.live_text, b.currentMa?.let { "${kotlin.math.abs(it)}" } ?: "-", f1(b.tempC.toDouble()), "${b.voltMv}"))
        } else {
            n.setContentTitle(getString(R.string.lab_running)); n.setContentText(getString(R.string.lab_running_sub))
        }
        return n.build()
    }

    private fun onBattery() {
        val b = Bat.read(this); val now = System.currentTimeMillis()
        val key = "${Labs.liveNotif}|${b.pct.toInt()}|${b.charging}|${b.currentMa}|${b.tempC}"
        if (key != lastText && now - lastNotif > 5000) { lastText = key; lastNotif = now; nm.notify(NID, build(b)) }
        if (Labs.chargeAlarm) {
            if (b.charging && b.pct >= Labs.chargeLimit && !chargeSent) {
                chargeSent = true
                alert(NID_CHARGE, getString(R.string.alert_charge_title, b.pct.toInt()), getString(R.string.alert_charge_text))
            }
            if (!b.charging || b.pct < Labs.chargeLimit - 3) chargeSent = false
        }
        if (Labs.heatAlert) {
            if (b.tempC >= Labs.HEAT_C && !heatSent) { heatSent = true; alert(NID_HEAT, getString(R.string.alert_heat_title, f1(b.tempC.toDouble())), getString(R.string.alert_heat_text)) }
            if (b.tempC < Labs.HEAT_C - 3) heatSent = false
        }
    }

    private fun onScreenOff() {
        if (Labs.standby) { val b = Bat.read(this); offAt = System.currentTimeMillis(); offPct = if (b.charging) -1f else b.pct }
        if (!Labs.autoClean) return
        val now = System.currentTimeMillis()
        if (now - lastClean < 30 * 60_000L) return
        lastClean = now
        App.safe("lab auto clean") { Thread.sleep(3000); Mem.clean(applicationContext, false) }
    }

    /** 화면이 30분 넘게 꺼져 있었고 그동안 충전하지 않았으면: 쓴 % · 시간당 소모 · 판정을 알림 */
    private fun onScreenOn() {
        if (!Labs.standby || offPct < 0 || offAt == 0L) return
        val b = Bat.read(this); val ms = System.currentTimeMillis() - offAt; val start = offPct
        offAt = 0L; offPct = -1f
        if (b.charging || ms < 30 * 60_000L || b.pct > start) return
        val used = (start - b.pct).toDouble(); val rate = used / (ms / 3_600_000.0)
        val verdict = getString(when (DrainCalc.offVerdict(rate).second) { 0 -> R.string.standby_ok; 1 -> R.string.standby_bit; else -> R.string.standby_high })
        alert(NID_STANDBY, getString(R.string.standby_title, fmtDurL(ms), f1(used), f1(rate)), verdict)
    }
    private fun fmtDurL(ms: Long): String { val m = ms / 60_000; return if (m >= 60) getString(R.string.dur_hm, m / 60, m % 60) else getString(R.string.dur_m, m) }

    private fun alert(id: Int, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return
        nm.notify(id, NotificationCompat.Builder(this, CH_ALERT).setSmallIcon(R.drawable.ic_stat).setContentTitle(title).setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true)
            .setContentIntent(openApp()).build())
    }

    companion object {
        const val CH_LIVE = "lab_live"; const val CH_ALERT = "lab_alert"
        const val NID = 41; const val NID_CHARGE = 42; const val NID_HEAT = 43; const val NID_STANDBY = 44
    }
}

/** 재부팅 · 업데이트 뒤: 켠 실험 기능 다시 시작, 위젯 다시 그림 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED && i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (Labs.needService) Labs.sync(c)
        App.safe("boot widget") { Widget.update(c) }
    }
}

// =================== 설정 › 실험실 ===================
@Composable
fun LabsCard() {
    val c = LocalContext.current; val p = LocalPal.current
    var confirm by remember { mutableStateOf(false) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    fun changed() {
        Labs.save(); Labs.sync(c)
        if (Labs.needService && Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            perm.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    NowCard(stringResource(R.string.labs_title)) {
        Text(stringResource(R.string.labs_warn), color = p.warn, fontSize = 13.sp, lineHeight = 18.sp,
            modifier = Modifier.fillMaxWidth().clip(CtlShape).background(p.warn.copy(alpha = 0.12f)).padding(10.dp))
        LabRow(stringResource(R.string.lab_live), stringResource(R.string.lab_live_desc), Labs.liveNotif) { Labs.liveNotif = it; changed() }
        LabRow(stringResource(R.string.lab_charge), stringResource(R.string.lab_charge_desc), Labs.chargeAlarm) { Labs.chargeAlarm = it; changed() }
        if (Labs.chargeAlarm) {
            val lv = listOf(80, 85, 90, 95)
            Text(stringResource(R.string.lab_charge_lvl), color = p.sub, fontSize = 13.sp)
            Choice(lv.map { "$it%" }, lv.indexOf(Labs.chargeLimit).coerceAtLeast(0)) { Labs.chargeLimit = lv[it]; Labs.save() }
        }
        LabRow(stringResource(R.string.lab_heat), stringResource(R.string.lab_heat_desc), Labs.heatAlert) { Labs.heatAlert = it; changed() }
        LabRow(stringResource(R.string.lab_clean), stringResource(R.string.lab_clean_desc), Labs.autoClean) {
            if (it) confirm = true else { Labs.autoClean = false; changed() }
        }
        if (!Mem.canClean(c)) Hint(Mem.cannot())
        LabRow(stringResource(R.string.lab_standby), stringResource(R.string.lab_standby_desc), Labs.standby) { Labs.standby = it; changed() }
        Hint(stringResource(R.string.labs_note))
        LabRow(tr("그때까지 버틸까", "Will it last until then?"), tr("내 소모 속도로 정한 시각의 잔량을 어림해요. 기록이 이틀쯤 쌓여야 하고, 평소와 다르게 쓰면 빗나가요.",
            "Estimates the level at a time you pick from your own drain speed. It needs about two days of log and is off when you use the phone differently."), Labs.planner) { Labs.planner = it; Labs.save() }
        // 시스템 튜닝 (Android 설정을 바꿈 · 경고 · 백업 · 모두 되돌리기)
        SysTuneSection { n, d, on, f -> LabRow(n, d, on, f) }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false }, containerColor = p.surface,
        title = { Text(stringResource(R.string.lab_clean_confirm_title)) },
        text = { Text(stringResource(R.string.lab_clean_confirm)) },
        confirmButton = { TextButton({ confirm = false; Labs.autoClean = true; changed() }) { Text(stringResource(R.string.lab_turn_on)) } },
        dismissButton = { TextButton({ confirm = false }) { Text(stringResource(R.string.lab_cancel)) } })
}

@Composable
private fun LabRow(name: String, desc: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text("🧪 $name", color = p.text, fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
            Hint(desc)
        }
        Switch(on, onChange)
    }
}
