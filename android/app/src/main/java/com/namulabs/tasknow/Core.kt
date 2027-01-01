package com.namulabs.tasknow

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

const val PKG = "com.namulabs.tasknow"
const val EMAIL = "kgy9948@naver.com"
const val X_URL = "https://x.com/daenamu_Labs"
const val DONATE_URL = "https://kgy9948.github.io/#support"
const val SITE_URL = "https://kgy9948.github.io/TapCare/"
const val GITHUB_URL = "https://github.com/kgy9948/TapCare"
// PC 없이: Shizuku 로 같은 허용을 폰 안에서 (Shizuku.kt)
// Android 14+ 는 dumpsys 에 DUMP 와 '사용 정보' 권한(PACKAGE_USAGE_STATS) 둘 다 요구 — 설정의 사용 정보 접근 허용만으로는 부족한 폰이 있음
const val ADB_GRANT = "adb shell \"pm grant $PKG android.permission.DUMP; pm grant $PKG android.permission.PACKAGE_USAGE_STATS\""

class App : Application() {
    override fun attachBaseContext(base: Context) { super.attachBaseContext(base); Say.init(base) }
    override fun onCreate() {
        super.onCreate()
        // 튕기면 원인을 파일로 남김 (설정 › 권한 아래 '마지막 튕김'에서 보고 복사) — 그다음은 원래대로 Android 에 넘김
        // Shizuku 바인더가 늦게 도착하면 화면의 'Shizuku 로 허용' 상태를 다시 보게
        runCatching { rikka.shizuku.Shizuku.addBinderReceivedListenerSticky { Hub.tick++ } }
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try {
                val sw = java.io.StringWriter(); e.printStackTrace(java.io.PrintWriter(sw))
                java.io.File(filesDir, "last_crash.txt").writeText(
                    "${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date())} · TapCare ${runCatching { packageManager.getPackageInfo(packageName, 0).versionName }.getOrNull()} · Android ${android.os.Build.VERSION.RELEASE} · ${android.os.Build.MODEL}\nthread ${t.name}\n${sw.toString().take(6000)}")
            } catch (_: Throwable) {}
            prev?.uncaughtException(t, e)
        }
        Prefs.init(this)
        Labs.init(this)
        Setup.init(this)
        Hub.ctx = applicationContext
        safe("system mark") { Marks.noteSystem(this) }
        SampleJob.schedule(this)
        // 앱이 살아 있는 동안엔 화면 켜짐/꺼짐 · 충전기 연결 순간도 기록 (그래프 정확도)
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_POWER_CONNECTED); addAction(Intent.ACTION_POWER_DISCONNECTED)
        }
        registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { safe("screen/power sample") { Samples.record(c.applicationContext); Widget.update(c.applicationContext) } }
        }, f)
        safe("startup") { Samples.record(this); Trash.purgeOld(this) }
    }
    companion object {
        val bg = Executors.newSingleThreadExecutor()
        /** 백그라운드에서 실패해도 앱 전체가 꺼지지 않게 (기록만 남김) */
        fun safe(what: String, block: () -> Unit) = bg.execute {
            try { block() } catch (e: Throwable) { android.util.Log.e("TapCare", "$what failed", e); Hub.lastError = "$what: $e".take(300) }
        }
    }
}

object Prefs {
    private lateinit var sp: SharedPreferences
    var theme by mutableStateOf("auto")          // auto · light · dark
    var sampleMin by mutableIntStateOf(15)      // 배터리 기록 간격 (0 = 끔)
    var useTrash by mutableStateOf(true)        // 지울 때 휴지통으로
    var cleanSystem by mutableStateOf(false)    // 메모리 정리에 시스템 앱 포함
    fun init(c: Context) {
        sp = c.getSharedPreferences("tasknow", Context.MODE_PRIVATE)
        theme = sp.getString("theme", "auto")!!; sampleMin = sp.getInt("sampleMin", 15)
        useTrash = sp.getBoolean("useTrash", true); cleanSystem = sp.getBoolean("cleanSystem", false)
    }
    fun save() = sp.edit().putString("theme", theme).putInt("sampleMin", sampleMin)
        .putBoolean("useTrash", useTrash).putBoolean("cleanSystem", cleanSystem).apply()
}

// ---------- 표시 형식 ----------
fun fmtBytes(b: Long): String {
    if (b < 1024) return "$b B"
    val u = arrayOf("KB", "MB", "GB", "TB"); var v = b / 1024.0; var i = 0
    while (v >= 1024 && i < u.size - 1) { v /= 1024; i++ }
    return when { v >= 100 -> "%.0f %s".format(v, u[i]); v >= 10 -> "%.1f %s".format(v, u[i]); else -> "%.2f %s".format(v, u[i]) }
}
fun fmtDur(ms: Long): String {
    val s = ms / 1000; val m = s / 60; val h = m / 60; val d = h / 24
    return when { d > 0 -> tr("${d}일 ${h % 24}시간", "${d} d ${h % 24} h"); h > 0 -> tr("${h}시간 ${m % 60}분", "${h} h ${m % 60} min"); m > 0 -> tr("${m}분", "${m} min"); s > 0 -> tr("${s}초", "${s} s"); else -> "0" }
}
fun fmtAgo(t: Long): String {
    if (t <= 0) return tr("기록 없음", "No record")
    val d = System.currentTimeMillis() - t
    return when { d < 60_000 -> tr("방금", "Just now"); d < 3_600_000 -> tr("${d / 60_000}분 전", "${d / 60_000} min ago"); d < 86_400_000 -> tr("${d / 3_600_000}시간 전", "${d / 3_600_000} h ago"); else -> tr("${d / 86_400_000}일 전", "${d / 86_400_000} days ago") }
}
fun fmtDate(t: Long): String = SimpleDateFormat("yyyy-MM-dd", Locale.KOREA).format(Date(t))
fun fmtTime(t: Long): String = SimpleDateFormat("M/d HH:mm", Locale.KOREA).format(Date(t))
fun f1(v: Double) = "%.1f".format(v)

// ---------- 화면 이동 ----------
fun Context.go(i: Intent, fallback: Intent? = null) {
    try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {
        try { if (fallback != null) startActivity(fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) else toast(tr("이 폰에서는 열 수 없는 화면이에요", "This phone can't open that screen")) }
        catch (_: Exception) { toast(tr("이 폰에서는 열 수 없는 화면이에요", "This phone can't open that screen")) }
    }
}
fun Context.toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_SHORT).show()
fun Context.openUrl(u: String) = go(Intent(Intent.ACTION_VIEW, Uri.parse(u)))
fun settingsIntent(action: String) = Intent(action)
fun appInfoIntent(pkg: String) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null))
fun uninstallIntent(pkg: String) = Intent(Intent.ACTION_DELETE, Uri.parse("package:$pkg"))
fun Context.copyText(s: String) {
    val cm = getSystemService(android.content.ClipboardManager::class.java)
    cm.setPrimaryClip(android.content.ClipData.newPlainText("TapCare", s)); toast(tr("복사했어요", "Copied"))
}
