package com.namulabs.tasknow

import android.Manifest
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.app.usage.NetworkStats
import android.app.usage.NetworkStatsManager
import android.app.usage.StorageStatsManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.os.Build
import android.os.Environment
import android.os.PowerManager
import android.os.Process
import android.os.storage.StorageManager
import android.provider.Settings
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationManagerCompat
import androidx.core.graphics.drawable.toBitmap

object Access {
    fun usage(c: Context): Boolean {
        val ops = c.getSystemService(AppOpsManager::class.java)
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
                   else @Suppress("DEPRECATION") ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), c.packageName)
        return if (mode == AppOpsManager.MODE_DEFAULT) c.checkSelfPermission(Manifest.permission.PACKAGE_USAGE_STATS) == PackageManager.PERMISSION_GRANTED
               else mode == AppOpsManager.MODE_ALLOWED
    }
    fun files(): Boolean = if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager() else true
    fun dump(c: Context) = c.checkSelfPermission("android.permission.DUMP") == PackageManager.PERMISSION_GRANTED
    fun usageIntent() = Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
    fun filesIntent(): Intent = if (Build.VERSION.SDK_INT >= 30)
        Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, android.net.Uri.parse("package:$PKG")) else Intent(Settings.ACTION_SETTINGS)
}

// ---------- 앱별 사용 (이벤트 기반: 원하는 기간을 정확하게) ----------
class AppUse(val pkg: String) {
    var fg = 0L; var fgs = 0L; var fgsOff = 0L; var launches = 0; var lastFg = 0L
    var wifiBg = 0L; var wifiFg = 0L; var mobBg = 0L; var mobFg = 0L
    /** 백그라운드(포그라운드 서비스)로 돈 구간들 */
    internal val fgsIv = ArrayList<LongArray>(); internal var lastEnd = 0L
    val bgBytes get() = wifiBg + mobBg
    val allBytes get() = wifiBg + mobBg + wifiFg + mobFg
}
class UsageResult(val from: Long, val to: Long, val apps: Map<String, AppUse>, val screenOn: List<LongArray>, val wakes: Int) {
    val screenOnMs get() = screenOn.sumOf { it[1] - it[0] }
}

object Usage {
    fun collect(c: Context, from: Long, to: Long = System.currentTimeMillis()): UsageResult {
        val usm = c.getSystemService(UsageStatsManager::class.java)
        val apps = HashMap<String, AppUse>()
        fun A(p: String) = apps.getOrPut(p) { AppUse(p) }
        val open = HashMap<String, Int>(); val fgStart = HashMap<String, Long>(); val seen = HashSet<String>()
        val fgsStart = HashMap<String, Long>(); val fgsSeen = HashSet<String>()
        val screen = ArrayList<LongArray>(); var scrStart: Long? = null; var scrSeen = false; var wakes = 0
        val ev = usm.queryEvents(from, to); val e = UsageEvents.Event()
        while (ev.hasNextEvent()) {
            ev.getNextEvent(e); val t = e.timeStamp; val p = e.packageName ?: continue
            when (e.eventType) {
                1 -> { // ACTIVITY_RESUMED
                    val n = open[p] ?: 0
                    if (n == 0) { fgStart[p] = t; val a = A(p); if (t - a.lastEnd > 5000) a.launches++ }
                    open[p] = n + 1; seen += p
                }
                2 -> { // ACTIVITY_PAUSED
                    val n = open[p] ?: 0; val a = A(p)
                    if (n > 0) { if (n == 1) { a.fg += t - (fgStart[p] ?: t); a.lastEnd = t; a.lastFg = t }; open[p] = n - 1 }
                    else if (p !in seen) { a.fg += t - from; a.lastEnd = t; a.lastFg = t; seen += p }
                }
                19 -> { val k = p + "/" + e.className; fgsStart[k] = t; fgsSeen += k } // FOREGROUND_SERVICE_START
                20 -> { // FOREGROUND_SERVICE_STOP
                    val k = p + "/" + e.className
                    val s = fgsStart.remove(k) ?: if (k !in fgsSeen) from else null
                    if (s != null) A(p).fgsIv += longArrayOf(s, t); fgsSeen += k
                }
                15 -> { if (scrStart == null) { scrStart = t; wakes++ }; scrSeen = true } // SCREEN_INTERACTIVE
                16 -> { // SCREEN_NON_INTERACTIVE
                    val s = scrStart ?: if (!scrSeen) from else null
                    if (s != null) screen += longArrayOf(s, t); scrStart = null; scrSeen = true
                }
                26 -> { // DEVICE_SHUTDOWN: 열린 것 모두 닫기
                    for ((k, s) in fgsStart) A(k.substringBefore('/')).fgsIv += longArrayOf(s, t); fgsStart.clear()
                    for ((pk, n) in open) if (n > 0) A(pk).fg += t - (fgStart[pk] ?: t); open.clear()
                    scrStart?.let { screen += longArrayOf(it, t) }; scrStart = null
                }
            }
        }
        for ((k, s) in fgsStart) A(k.substringBefore('/')).fgsIv += longArrayOf(s, to)
        for ((pk, n) in open) if (n > 0) { val a = A(pk); a.fg += to - (fgStart[pk] ?: to); a.lastFg = to }
        scrStart?.let { screen += longArrayOf(it, to) }
        if (!scrSeen && c.getSystemService(PowerManager::class.java).isInteractive) screen += longArrayOf(from, to)
        for (a in apps.values) {
            val iv = merge(a.fgsIv); a.fgs = iv.sumOf { it[1] - it[0] }
            a.fgsOff = (a.fgs - iv.sumOf { DrainCalc.overlap(it[0], it[1], screen) }).coerceAtLeast(0)
        }
        network(c, from, to, apps)
        return UsageResult(from, to, apps, screen, wakes)
    }

    internal fun merge(iv: List<LongArray>): List<LongArray> {
        if (iv.isEmpty()) return iv
        val s = iv.sortedBy { it[0] }; val out = ArrayList<LongArray>(); var cur = s[0].copyOf()
        for (x in s.drop(1)) if (x[0] <= cur[1]) cur[1] = maxOf(cur[1], x[1]) else { out += cur; cur = x.copyOf() }
        out += cur; return out
    }

    private fun network(c: Context, from: Long, to: Long, apps: HashMap<String, AppUse>) {
        val nsm = c.getSystemService(NetworkStatsManager::class.java); val pm = c.packageManager
        val uidPkg = HashMap<Int, String?>()
        for (type in intArrayOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) try {
            val st = nsm.querySummary(type, null, from, to); val b = NetworkStats.Bucket()
            while (st.hasNextBucket()) {
                st.getNextBucket(b); if (b.uid < 0) continue
                if (b.uid >= 100000) continue   // 다른 사용자 공간(보안 폴더 · 듀얼 앱): 패키지를 알 수 없음 → 건너뜀 (예전엔 여기서 나머지 집계가 통째로 멈췄음)
                val pkg = uidPkg.getOrPut(b.uid) { if (b.uid == 1000) "android" else Apps.pkgsOf(c, b.uid)?.firstOrNull() } ?: continue
                val a = apps.getOrPut(pkg) { AppUse(pkg) }; val bytes = b.rxBytes + b.txBytes
                val fg = b.state == NetworkStats.Bucket.STATE_FOREGROUND
                if (type == ConnectivityManager.TYPE_WIFI) { if (fg) a.wifiFg += bytes else a.wifiBg += bytes }
                else { if (fg) a.mobFg += bytes else a.mobBg += bytes }
            }
            st.close()
        } catch (_: Exception) {}
    }

    /** 앱별 마지막 사용 (1년) */
    fun lastUsed(c: Context): Map<String, Long> = try {
        val usm = c.getSystemService(UsageStatsManager::class.java); val now = System.currentTimeMillis()
        usm.queryAndAggregateUsageStats(now - 365L * 86_400_000, now).mapValues { it.value.lastTimeUsed }
    } catch (_: Exception) { emptyMap() }
}

// ---------- 설치된 앱 ----------
class AppItem(val pkg: String, val label: String, val system: Boolean, val uid: Int, val enabled: Boolean, val installed: Long,
              val updated: Long, val version: String, val sourceDir: String, val split: Boolean, val targetSdk: Int) {
    var appB = 0L; var dataB = 0L; var cacheB = 0L; var lastUsed = 0L; var fg7 = 0L; var data30 = 0L
    var unrestricted = false; var perms: List<String> = emptyList(); var special: List<String> = emptyList()
    val total get() = appB + dataB
}

/** 배터리 · 권한 관련 특별 상태 (다른 앱이 백그라운드에서 오래 살아 있을 수 있는 이유) */
class Flags(val unrestricted: Set<String>, val bgLocation: Set<String>, val a11y: Set<String>, val listeners: Set<String>,
            val admins: Set<String>, val ime: String?, val home: Set<String>, val wallpaper: String?)

object Apps {
    val PERMS get() = listOf(
        tr("위치", "Location") to listOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION),
        tr("백그라운드 위치", "Background location") to listOf("android.permission.ACCESS_BACKGROUND_LOCATION"),
        tr("카메라", "Camera") to listOf(Manifest.permission.CAMERA),
        tr("마이크", "Microphone") to listOf(Manifest.permission.RECORD_AUDIO),
        tr("연락처", "Contacts") to listOf(Manifest.permission.READ_CONTACTS),
        tr("문자", "SMS") to listOf(Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS, Manifest.permission.RECEIVE_SMS),
        tr("전화", "Phone") to listOf(Manifest.permission.CALL_PHONE, Manifest.permission.READ_PHONE_STATE),
        tr("통화 기록", "Call log") to listOf(Manifest.permission.READ_CALL_LOG),
        tr("캘린더", "Calendar") to listOf(Manifest.permission.READ_CALENDAR),
        tr("신체 센서", "Body sensors") to listOf(Manifest.permission.BODY_SENSORS),
        tr("신체 활동", "Physical activity") to listOf("android.permission.ACTIVITY_RECOGNITION"),
        tr("근처 기기", "Nearby devices") to listOf("android.permission.BLUETOOTH_SCAN", "android.permission.NEARBY_WIFI_DEVICES"),
        tr("사진 · 동영상", "Photos · videos") to listOf("android.permission.READ_MEDIA_IMAGES", "android.permission.READ_MEDIA_VIDEO", Manifest.permission.READ_EXTERNAL_STORAGE),
        tr("알림", "Notifications") to listOf("android.permission.POST_NOTIFICATIONS"),
    )

    fun flags(c: Context, pkgs: Collection<String>): Flags {
        val pm = c.packageManager; val pw = c.getSystemService(PowerManager::class.java)
        val unr = pkgs.filter { try { pw.isIgnoringBatteryOptimizations(it) } catch (_: Exception) { false } }.toSet()
        val bgl = pkgs.filter { pm.checkPermission("android.permission.ACCESS_BACKGROUND_LOCATION", it) == PackageManager.PERMISSION_GRANTED }.toSet()
        val a11y = (try { Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) } catch (_: Exception) { null })
            ?.split(':')?.mapNotNull { it.substringBefore('/').takeIf { s -> s.isNotBlank() } }?.toSet() ?: emptySet()
        val lis = try { NotificationManagerCompat.getEnabledListenerPackages(c) } catch (_: Exception) { emptySet() }
        val adm = try { c.getSystemService(DevicePolicyManager::class.java).activeAdmins?.map { it.packageName }?.toSet() } catch (_: Exception) { null } ?: emptySet()
        val ime = try { Settings.Secure.getString(c.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/') } catch (_: Exception) { null }
        val home = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0).map { it.activityInfo.packageName }.toSet()
        val wp = try { WallpaperManager.getInstance(c).wallpaperInfo?.packageName } catch (_: Exception) { null }
        return Flags(unr, bgl, a11y, lis, adm, ime, home, wp)
    }

    /** 모든 앱 + 크기 · 마지막 사용 · 7일 사용 시간 · 30일 데이터 · 권한 */
    fun load(c: Context, progress: (Float) -> Unit = {}): Pair<List<AppItem>, Flags> {
        val pm = c.packageManager
        val infos = pm.getInstalledApplications(PackageManager.GET_META_DATA)
        val list = infos.map { ai ->
            val pi = try { pm.getPackageInfo(ai.packageName, 0) } catch (_: Exception) { null }
            AppItem(ai.packageName, ai.loadLabel(pm).toString(), ai.flags and ApplicationInfo.FLAG_SYSTEM != 0 && ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0,
                ai.uid, ai.enabled, pi?.firstInstallTime ?: 0, pi?.lastUpdateTime ?: 0, pi?.versionName ?: "", ai.sourceDir ?: "",
                !ai.splitSourceDirs.isNullOrEmpty(), ai.targetSdkVersion)
        }
        val usage = Access.usage(c)
        if (usage) {
            val ssm = c.getSystemService(StorageStatsManager::class.java); val me = Process.myUserHandle()
            list.forEachIndexed { i, a ->
                try { val s = ssm.queryStatsForPackage(StorageManager.UUID_DEFAULT, a.pkg, me); a.appB = s.appBytes; a.dataB = s.dataBytes; a.cacheB = s.cacheBytes } catch (_: Exception) {}
                if (i % 20 == 0) progress(0.7f * i / list.size)
            }
            val lu = Usage.lastUsed(c); list.forEach { a -> a.lastUsed = lu[a.pkg] ?: 0 }
            progress(0.8f)
            val now = System.currentTimeMillis()
            val u7 = Usage.collect(c, now - 7 * 86_400_000L, now)
            val u30 = try { netTotals(c, now - 30 * 86_400_000L, now) } catch (_: Exception) { emptyMap() }
            list.forEach { a -> a.fg7 = u7.apps[a.pkg]?.fg ?: 0; a.data30 = u30[a.uid] ?: 0 }
        } else list.forEach { a -> a.appB = try { java.io.File(a.sourceDir).length() } catch (_: Exception) { 0 } }
        progress(0.9f)
        val fl = flags(c, list.map { it.pkg })
        list.forEach { a ->
            a.unrestricted = a.pkg in fl.unrestricted
            a.perms = PERMS.filter { (_, ps) -> ps.any { pm.checkPermission(it, a.pkg) == PackageManager.PERMISSION_GRANTED } }.map { it.first }
            a.special = buildList {
                if (a.pkg in fl.a11y) add(tr("접근성 서비스", "Accessibility service")); if (a.pkg in fl.listeners) add(tr("알림 읽기", "Notification access"))
                if (a.pkg in fl.admins) add(tr("기기 관리자", "Device admin")); if (a.unrestricted) add(tr("배터리 제한 없음", "Unrestricted battery"))
            }
        }
        progress(1f)
        return list to fl
    }

    private fun netTotals(c: Context, from: Long, to: Long): Map<Int, Long> {
        val nsm = c.getSystemService(NetworkStatsManager::class.java); val m = HashMap<Int, Long>()
        for (type in intArrayOf(ConnectivityManager.TYPE_WIFI, ConnectivityManager.TYPE_MOBILE)) try {
            val st = nsm.querySummary(type, null, from, to); val b = NetworkStats.Bucket()
            while (st.hasNextBucket()) { st.getNextBucket(b); m[b.uid] = (m[b.uid] ?: 0) + b.rxBytes + b.txBytes }
            st.close()
        } catch (_: Exception) {}
        return m
    }

    fun label(c: Context, pkg: String): String = try { c.packageManager.getApplicationInfo(pkg, 0).loadLabel(c.packageManager).toString() } catch (_: Exception) { pkg }
    fun isSystem(c: Context, pkg: String) = try { c.packageManager.getApplicationInfo(pkg, 0).flags and ApplicationInfo.FLAG_SYSTEM != 0 } catch (_: Exception) { true }

    /** UID 의 패키지들. 다른 사용자 공간의 UID 는 권한이 없어 예외가 나므로 null (예전엔 이 예외로 앱이 튕겼음) */
    fun pkgsOf(c: Context, uid: Int): Array<String>? = try { c.packageManager.getPackagesForUid(uid) } catch (_: Exception) { null }

    /** 사용자 공간 이름 (삼성: 듀얼 앱 95, 보안 폴더 150~160) */
    fun space(user: Int) = when (user) { 95 -> tr("듀얼 앱", "Dual app"); in 150..160 -> tr("보안 폴더", "Secure Folder"); else -> tr("다른 사용자 공간 $user", "Other user space ${user}") }

    /** UID → 이름 (정밀 분석 표에 씀) */
    fun uidName(c: Context, uid: Int): Pair<String, String?> {
        when (uid) {
            0 -> return tr("커널 · 루트", "Kernel · root") to null; 1000 -> return tr("Android 시스템", "Android system") to "android"; 1001 -> return tr("전화 서비스", "Phone service") to null
            1002 -> return tr("블루투스", "Bluetooth") to null; 1010 -> return "Wi-Fi" to null; 1013 -> return tr("미디어 서버", "Media server") to null
            1041 -> return tr("오디오 서버", "Audio server") to null; 1046 -> return tr("미디어 코덱", "Media codec") to null; 1047 -> return tr("카메라 서버", "Camera server") to null
            -5 -> return tr("핫스팟 · 테더링", "Hotspot · tethering") to null; -4 -> return tr("지워진 앱", "Removed app") to null
        }
        val user = uid / 100000
        if (user != 0 && uid >= 0) {
            // 다른 사용자 공간(보안 폴더 · 듀얼 앱 · 업무 프로필)의 앱: 이 공간에서 패키지를 물으면 권한 오류 → 같은 앱이 기본 공간에 있으면 그 이름으로
            val base = pkgsOf(c, uid % 100000)?.firstOrNull { !it.startsWith("com.android.") && !it.startsWith("android") }
            val sp = space(user)
            return (if (base != null) label(c, base) + " ($sp)" else tr("$sp 앱 · UID ${uid % 100000}", "${sp} app · UID ${uid % 100000}")) to null
        }
        val pk = pkgsOf(c, uid)
        if (pk.isNullOrEmpty()) return "UID $uid" to null
        val main = pk.firstOrNull { !it.startsWith("com.android.") && !it.startsWith("android") } ?: pk[0]
        return label(c, main) + (if (pk.size > 1) tr(" 외 ${pk.size - 1}", " +${pk.size - 1} more") else "") to main
    }
}

// ---------- 배터리 의심 앱 ----------
data class Suspect(val pkg: String, val label: String, val score: Double, val reasons: List<String>, val use: AppUse)

object Suspects {
    fun rank(c: Context, u: UsageResult, fl: Flags): List<Suspect> {
        val h = 3_600_000.0; val mb = 1024.0 * 1024
        return u.apps.values.filter { it.pkg != PKG }.mapNotNull { a ->
            var s = 0.0; val r = ArrayList<String>()
            if (a.fgsOff > 60_000) { s += minOf(a.fgsOff / h, 8.0) * 2.5; r += tr("화면 꺼진 동안 계속 실행 ${fmtDur(a.fgsOff)}", "Kept running with the screen off ${fmtDur(a.fgsOff)}") }
            val fgsOn = a.fgs - a.fgsOff
            if (fgsOn > 10 * 60_000) { s += minOf(fgsOn / h, 8.0) * 0.8; r += tr("화면 켜진 동안 백그라운드 실행 ${fmtDur(fgsOn)}", "Ran in the background with the screen on ${fmtDur(fgsOn)}") }
            if (a.mobBg > 5 * mb) { s += a.mobBg / mb * 0.08; r += tr("백그라운드 모바일 데이터 ${fmtBytes(a.mobBg)}", "Background mobile data ${fmtBytes(a.mobBg)}") }
            if (a.wifiBg > 30 * mb) { s += a.wifiBg / mb * 0.025; r += tr("백그라운드 Wi-Fi 데이터 ${fmtBytes(a.wifiBg)}", "Background Wi-Fi data ${fmtBytes(a.wifiBg)}") }
            if (s < 0.5) return@mapNotNull null
            if (a.pkg in fl.unrestricted) { s += 1; r += tr("배터리 사용 '제한 없음'", "Battery use is unrestricted") }
            if (a.pkg in fl.bgLocation) { s += 1.5; r += tr("항상 위치 허용", "Always allowed to use location") }
            if (a.pkg in fl.a11y) { s += 0.5; r += tr("접근성 서비스 켜짐", "Accessibility service on") }
            if (a.pkg in fl.listeners) { s += 0.3; r += tr("알림 읽기 허용", "Can read notifications") }
            Suspect(a.pkg, Apps.label(c, a.pkg), s, r, a)
        }.sortedByDescending { it.score }
    }
    /** 화면 켜고 오래 쓴 앱 (화면 켜짐 소모의 원인) */
    fun heavyUse(c: Context, u: UsageResult) = u.apps.values.filter { it.fg > 60_000 && it.pkg != PKG }.sortedByDescending { it.fg }
}

// ---------- 아이콘 ----------
object Icons {
    private val cache = LruCache<String, ImageBitmap>(400)
    fun get(c: Context, pkg: String): ImageBitmap? {
        cache.get(pkg)?.let { return it }
        return try {
            val b = c.packageManager.getApplicationIcon(pkg).toBitmap(96, 96, Bitmap.Config.ARGB_8888).asImageBitmap()
            cache.put(pkg, b); b
        } catch (_: Exception) { null }
    }
}
