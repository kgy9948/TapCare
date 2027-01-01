package com.namulabs.tasknow

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons as MIcons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(base: Context) { super.attachBaseContext(Lang.wrap(base)); Say.init(base) }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val sys = isSystemInDarkTheme()
            val dark = when (Prefs.theme) { "dark" -> true; "light" -> false; else -> sys }
            DisposableEffect(dark) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
                    navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark })
                onDispose {}
            }
            NowTheme(dark) { if (Setup.show) SetupWizard { Setup.show = false } else Root() }
        }
        NowBoot.play(this, savedInstanceState, when (Prefs.theme) { "dark" -> true; "light" -> false; else -> NowBoot.systemDark(this) })
        FreeDroidWarn.korean = { resources.configuration.locales[0].language == "ko" }
        FreeDroidWarn.attach(this, savedInstanceState, { warnLook(this) }, ready = { !Setup.show && !NowBoot.showing })
    }
    override fun onResume() { super.onResume(); Hub.tick++; Hub.refreshBattery(this); if (Labs.needService) Labs.sync(this) }
}

private class Tab(val title: String, val icon: ImageVector)
private val TABS get() = listOf(Tab(tr("홈", "Home"), MIcons.Outlined.Home), Tab(tr("배터리", "Battery"), MIcons.Outlined.BatteryChargingFull),
    Tab(tr("앱", "Apps"), MIcons.Outlined.Apps), Tab(tr("저장 공간", "Storage"), MIcons.Outlined.SdStorage), Tab(tr("메모리", "Memory"), MIcons.Outlined.Memory), Tab(tr("작업", "Tasks"), MIcons.Outlined.Speed))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Root() {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var settings by rememberSaveable { mutableStateOf(false) }
    val p = LocalPal.current
    BackHandler(settings || tab != 0) { if (settings) settings = false else tab = 0 }
    Scaffold(
        containerColor = p.window,
        topBar = {
            TopAppBar(title = { Text(if (settings) tr("설정", "Settings") else if (tab == 0) "TapCare" else TABS[tab].title, fontWeight = FontWeight.Bold) },
                navigationIcon = { if (settings) IconButton({ settings = false }) { Icon(MIcons.Outlined.ArrowBack, tr("뒤로", "Back")) } },
                actions = { if (!settings) IconButton({ settings = true }) { Icon(MIcons.Outlined.Settings, tr("설정", "Settings")) } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = p.window))
        },
        bottomBar = {
            if (!settings) NavigationBar(containerColor = p.surface) {
                TABS.forEachIndexed { i, t ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(t.icon, null) },
                        label = { Text(t.title, fontSize = (11f / maxOf(1f, androidx.compose.ui.platform.LocalDensity.current.fontScale / 1.1f)).sp, maxLines = 1, softWrap = false) })
                }
            }
        }
    ) { pad ->
        Box(Modifier.padding(pad)) {
            if (settings) SettingsScreen() else when (tab) {
                0 -> HomeScreen { tab = it }
                1 -> BatteryScreen()
                2 -> AppsScreen()
                3 -> StorageScreen()
                4 -> MemoryScreen()
                else -> TaskScreen()
            }
        }
    }
}

/** 모든 탭 공통: 카드들을 세로로 */
@Composable
fun Page(content: LazyListScope.() -> Unit) =
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(14.dp, 6.dp, 14.dp, 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)

@Composable
fun AppIcon(pkg: String?, size: Dp = 36.dp) {
    val c = LocalContext.current
    val img by produceState<ImageBitmap?>(null, pkg) { value = if (pkg == null) null else withContext(Dispatchers.IO) { Icons.get(c, pkg) } }
    val b = img
    if (b != null) Image(b, null, Modifier.size(size))
    else Box(Modifier.size(size).clip(RoundedCornerShape(10.dp)).background(LocalPal.current.surface2))
}

/** 권한이 없을 때 안내 카드 */
@Composable
fun NeedAccess(title: String, why: String, btn: String, onClick: () -> Unit) {
    NowCard(title, why) { NowButton(btn, primary = true) { onClick() } }
}

/** 앱 상세 · 관리 시트 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppSheet(pkg: String, onDismiss: () -> Unit) {
    val c = LocalContext.current; val p = LocalPal.current
    val item = Hub.apps?.firstOrNull { it.pkg == pkg }
    val use = Hub.usage?.apps?.get(pkg)
    val sus = Hub.suspects.firstOrNull { it.pkg == pkg }
    var msg by remember { mutableStateOf<String?>(null) }
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = p.surface) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(pkg, 48.dp); Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(item?.label ?: Apps.label(c, pkg), fontWeight = FontWeight.Bold, fontSize = 18.sp, color = p.text)
                    Text(pkg, fontSize = 12.sp, color = p.sub)
                }
            }
            Spacer(Modifier.height(4.dp))
            item?.let {
                if (it.version.isNotEmpty()) KV(tr("버전", "Version"), it.version)
                KV(tr("크기 (앱 + 데이터)", "Size (app + data)"), fmtBytes(it.total)); KV(tr("  앱 · 데이터 · 캐시", "  App · data · cache"), "${fmtBytes(it.appB)} · ${fmtBytes(it.dataB - it.cacheB)} · ${fmtBytes(it.cacheB)}")
                KV(tr("마지막 사용", "Last used"), fmtAgo(it.lastUsed)); KV(tr("최근 7일 사용", "Used in the last 7 days"), fmtDur(it.fg7)); KV(tr("최근 30일 데이터", "Data in the last 30 days"), fmtBytes(it.data30))
                KV(tr("설치", "Installed"), fmtDate(it.installed)); KV(tr("종류", "Type"), if (it.system) tr("시스템 앱", "System app") else tr("사용자 앱", "User app"))
                if (it.perms.isNotEmpty()) KV(tr("권한", "Permissions"), it.perms.joinToString(", "))
                if (it.special.isNotEmpty()) KV(tr("특별", "Special"), it.special.joinToString(", "), p.warn)
            }
            use?.let {
                SectionTitle(tr("최근 ${arrayOf("24시간", "3일", "7일")[Hub.win]}", "Last ${arrayOf("24 hours", "3 days", "7 days")[Hub.win]}"))
                KV(tr("화면에서 사용", "Time on screen"), fmtDur(it.fg)); KV(tr("열린 횟수", "Opened"), tr("${it.launches}회", "${it.launches} times"))
                KV(tr("백그라운드 실행(포그라운드 서비스)", "Running in the background (foreground service)"), fmtDur(it.fgs)); KV(tr("  그중 화면 꺼진 동안", "  of that, screen off"), fmtDur(it.fgsOff), if (it.fgsOff > 600_000) p.warn else null)
                KV(tr("데이터 (백그라운드)", "Data (background)"), "${fmtBytes(it.allBytes)} (${fmtBytes(it.bgBytes)})")
            }
            sus?.let { s -> SectionTitle(tr("배터리 의심 이유", "Why it is suspected")); s.reasons.forEach { Text("• $it", fontSize = 13.5.sp, color = p.text) } }
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                c.packageManager.getLaunchIntentForPackage(pkg)?.let { li -> NowButton(tr("열기", "Open")) { c.go(li) } }
                NowButton(tr("앱 정보 · 강제 중지", "App info · force stop")) { c.go(appInfoIntent(pkg)) }
                NowButton(tr("백그라운드 끝내기", "End background")) { Hub.scope.launch { val r = Mem.clean(c, true, listOf(pkg)); msg = Mem.saidOne(item?.label ?: pkg, r) } }
                if (item?.system != true) NowButton(tr("삭제", "Uninstall")) { c.go(uninstallIntent(pkg)) }
                item?.let { NowButton(tr("APK 저장", "Save APK")) { Hub.scope.launch { msg = saveApk(c, it) } } }
                NowButton(tr("Play 스토어", "Play Store")) { c.openUrl("market://details?id=$pkg") }
            }
            msg?.let { Text(it, color = p.accent, fontSize = 13.sp) }
            Hint(tr("배터리 사용 제한은 '앱 정보 › 배터리'에서 '제한' 또는 '최적화'로 바꿀 수 있어요.", "To limit battery use, open App info › Battery and choose Restricted or Optimized."))
        }
    }
}


/** 다운로드 안의 폴더 이름: 옛 이름(TaskNow) 때부터 쓰던 폰은 그 폴더 그대로 */
private fun apkFolder(c: Context): String {
    val p = c.getSharedPreferences("tasknow", Context.MODE_PRIVATE)
    return p.getString("apkFolder", null) ?: (if (isUpdate(c)) "TaskNow" else "TapCare").also { p.edit().putString("apkFolder", it).apply() }
}
private fun isUpdate(c: Context) = runCatching { c.packageManager.getPackageInfo(c.packageName, 0).let { it.lastUpdateTime > it.firstInstallTime } }.getOrDefault(false)

/** APK 를 다운로드 안의 폴더에 복사 */
fun saveApk(c: Context, a: AppItem): String = try {
    val at = Downloads.save(c, apkFolder(c), "${fileSafe(a.label)}-${fileSafe(a.version)}.apk", "application/vnd.android.package-archive") { o -> File(a.sourceDir).inputStream().use { it.copyTo(o) } }
    tr("다운로드/$at 에 저장했어요", "Saved to Download/$at") + if (a.split) tr(" (분할 APK 라 기본 파일만)", " (split APK: base file only)") else ""
} catch (e: Exception) { tr("저장 실패: ${e.message}", "Could not save: ${e.message}") }

/** 배터리 기록을 CSV 로 */
fun saveLog(c: Context): String = try {
    val s = Samples.load(c)
    if (s.isEmpty()) tr("아직 기록이 없어요", "There is no log yet")
    else {
        val at = Downloads.save(c, apkFolder(c), "TapCare-battery-" + java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(java.util.Date()) + ".csv", "text/csv") { it.write(LogCsv.of(s).toByteArray()) }
        tr("다운로드/$at 에 저장했어요 (기록 ${s.size}줄)", "Saved to Download/$at (${s.size} entries)")
    }
} catch (e: Exception) { tr("저장 실패: ${e.message}", "Could not save: ${e.message}") }
