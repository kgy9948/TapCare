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
    override fun attachBaseContext(base: Context) { super.attachBaseContext(Lang.wrap(base)) }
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
private val TABS = listOf(Tab("홈", MIcons.Outlined.Home), Tab("배터리", MIcons.Outlined.BatteryChargingFull),
    Tab("앱", MIcons.Outlined.Apps), Tab("저장 공간", MIcons.Outlined.SdStorage), Tab("메모리", MIcons.Outlined.Memory), Tab("작업", MIcons.Outlined.Speed))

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
            TopAppBar(title = { Text(if (settings) "설정" else if (tab == 0) "TapCare" else TABS[tab].title, fontWeight = FontWeight.Bold) },
                navigationIcon = { if (settings) IconButton({ settings = false }) { Icon(MIcons.Outlined.ArrowBack, "뒤로") } },
                actions = { if (!settings) IconButton({ settings = true }) { Icon(MIcons.Outlined.Settings, "설정") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = p.window))
        },
        bottomBar = {
            if (!settings) NavigationBar(containerColor = p.surface) {
                TABS.forEachIndexed { i, t ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(t.icon, null) },
                        label = { Text(t.title, fontSize = 11.sp, maxLines = 1) })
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
                if (it.version.isNotEmpty()) KV("버전", it.version)
                KV("크기 (앱 + 데이터)", fmtBytes(it.total)); KV("  앱 · 데이터 · 캐시", "${fmtBytes(it.appB)} · ${fmtBytes(it.dataB - it.cacheB)} · ${fmtBytes(it.cacheB)}")
                KV("마지막 사용", fmtAgo(it.lastUsed)); KV("최근 7일 사용", fmtDur(it.fg7)); KV("최근 30일 데이터", fmtBytes(it.data30))
                KV("설치", fmtDate(it.installed)); KV("종류", if (it.system) "시스템 앱" else "사용자 앱")
                if (it.perms.isNotEmpty()) KV("권한", it.perms.joinToString(", "))
                if (it.special.isNotEmpty()) KV("특별", it.special.joinToString(", "), p.warn)
            }
            use?.let {
                SectionTitle("최근 ${arrayOf("24시간", "3일", "7일")[Hub.win]}")
                KV("화면에서 사용", fmtDur(it.fg)); KV("열린 횟수", "${it.launches}회")
                KV("백그라운드 실행(포그라운드 서비스)", fmtDur(it.fgs)); KV("  그중 화면 꺼진 동안", fmtDur(it.fgsOff), if (it.fgsOff > 600_000) p.warn else null)
                KV("데이터 (백그라운드)", "${fmtBytes(it.allBytes)} (${fmtBytes(it.bgBytes)})")
            }
            sus?.let { s -> SectionTitle("배터리 의심 이유"); s.reasons.forEach { Text("• $it", fontSize = 13.5.sp, color = p.text) } }
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                c.packageManager.getLaunchIntentForPackage(pkg)?.let { li -> NowButton("열기") { c.go(li) } }
                NowButton("앱 정보 · 강제 중지") { c.go(appInfoIntent(pkg)) }
                NowButton("백그라운드 끝내기") { Hub.scope.launch { val r = Mem.clean(c, true, listOf(pkg)); msg = "정리했어요 (${fmtBytes(r.freed)} 확보)" } }
                if (item?.system != true) NowButton("삭제") { c.go(uninstallIntent(pkg)) }
                item?.let { NowButton("APK 저장") { Hub.scope.launch { msg = saveApk(c, it) } } }
                NowButton("Play 스토어") { c.openUrl("market://details?id=$pkg") }
            }
            msg?.let { Text(it, color = p.accent, fontSize = 13.sp) }
            Hint("배터리 사용 제한은 '앱 정보 › 배터리'에서 '제한' 또는 '최적화'로 바꿀 수 있어요.")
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
    val name = "${a.label.replace(Regex("[\\\\/:*?\"<>|]"), "_")}-${a.version}.apk"
    if (Build.VERSION.SDK_INT >= 29) {
        val v = ContentValues().apply { put(MediaStore.Downloads.DISPLAY_NAME, name); put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + apkFolder(c)) }
        val uri = c.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v)!!
        c.contentResolver.openOutputStream(uri)!!.use { o -> File(a.sourceDir).inputStream().use { it.copyTo(o) } }
    } else {
        val d = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), apkFolder(c)).apply { mkdirs() }
        File(a.sourceDir).copyTo(File(d, name), true)
    }
    "다운로드/${apkFolder(c)}/$name 에 저장했어요" + if (a.split) " (분할 APK 라 기본 파일만)" else ""
} catch (e: Exception) { "저장 실패: ${e.message}" }
