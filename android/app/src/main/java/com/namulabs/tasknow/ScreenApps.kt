package com.namulabs.tasknow

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun AppsScreen() {
    val c = LocalContext.current; val p = LocalPal.current
    var mode by rememberSaveable { mutableIntStateOf(0) }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    var kind by rememberSaveable { mutableIntStateOf(0) }
    var q by rememberSaveable { mutableStateOf("") }
    var sheet by remember { mutableStateOf<String?>(null) }
    var openPerm by rememberSaveable { mutableStateOf<String?>(null) }
    val sel = remember { mutableStateMapOf<String, Boolean>() }
    LaunchedEffect(Hub.tick) { Hub.loadApps(c) }
    val apps = Hub.apps
    Page {
        item { Choice(listOf(tr("앱 목록", "App list"), tr("안 쓰는 앱", "Unused apps"), tr("권한 · 특별 접근", "Permissions · special access")), mode) { mode = it } }
        if (Hub.appsProg >= 0f) item { LinearProgressIndicator({ Hub.appsProg }, Modifier.fillMaxWidth()) }
        if (!Access.usage(c)) item { NeedAccess(tr("사용 정보 접근 허용", "Allow usage access"), tr("앱 크기 · 마지막 사용 · 사용 시간 · 데이터를 보려면 필요해요.", "Needed to see app sizes, last use, screen time and data."), tr("허용하러 가기", "Allow")) { c.go(Access.usageIntent()) } }
        if (apps == null) return@Page
        when (mode) {
            0 -> {
                item {
                    OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text(tr("앱 이름 찾기", "Find an app")) }, singleLine = true, shape = CtlShape)
                    Spacer(Modifier.height(6.dp))
                    Choice(listOf(tr("크기", "Size"), tr("최근 7일 사용", "Used in the last 7 days"), tr("마지막 사용", "Last used"), tr("30일 데이터", "Data, 30 days"), tr("캐시", "Cache"), tr("설치일", "Install date"), tr("이름", "Name")), sort) { sort = it }
                    Spacer(Modifier.height(4.dp))
                    Choice(listOf(tr("사용자 앱", "User apps"), tr("시스템 앱", "System apps"), tr("전체", "All")), kind) { kind = it }
                }
                val list = apps.filter { (kind == 2 || it.system == (kind == 1)) && (q.isBlank() || it.label.contains(q, true) || it.pkg.contains(q, true)) }
                    .let { l -> when (sort) {
                        0 -> l.sortedByDescending { it.total }; 1 -> l.sortedByDescending { it.fg7 }; 2 -> l.sortedByDescending { it.lastUsed }
                        3 -> l.sortedByDescending { it.data30 }; 4 -> l.sortedByDescending { it.cacheB }; 5 -> l.sortedByDescending { it.installed }
                        else -> l.sortedBy { it.label.lowercase() } } }
                item {
                    Hint(tr("${list.size}개 · 합계 ${fmtBytes(list.sumOf { it.total })} (캐시 ${fmtBytes(list.sumOf { it.cacheB })})", "${list.size} apps · ${fmtBytes(list.sumOf { it.total })} in total (cache ${fmtBytes(list.sumOf { it.cacheB })})"))
                }
                val mx = when (sort) { 1 -> list.maxOfOrNull { it.fg7 }; 3 -> list.maxOfOrNull { it.data30 }; 4 -> list.maxOfOrNull { it.cacheB }; else -> list.maxOfOrNull { it.total } }?.coerceAtLeast(1) ?: 1
                items(list, key = { it.pkg }) { a ->
                    val (right, v) = when (sort) {
                        1 -> fmtDur(a.fg7) to a.fg7; 2 -> fmtAgo(a.lastUsed) to null; 3 -> fmtBytes(a.data30) to a.data30
                        4 -> fmtBytes(a.cacheB) to a.cacheB; 5 -> fmtDate(a.installed) to null; else -> fmtBytes(a.total) to a.total
                    }
                    RowItem(a.label, "${fmtBytes(a.total)} · ${fmtAgo(a.lastUsed)}" + (if (a.special.isNotEmpty()) " · " + a.special.joinToString(", ") else ""),
                        right, lead = { AppIcon(a.pkg) }, frac = v?.let { it.toFloat() / mx }) { sheet = a.pkg }
                }
            }
            1 -> {
                val now = System.currentTimeMillis()
                val unused = apps.filter { !it.system && it.pkg != PKG && now - maxOf(it.lastUsed, it.installed) > 30L * 86_400_000 }.sortedByDescending { it.total }
                item {
                    NowCard(tr("30일 넘게 안 쓴 앱 ${unused.size}개", "${unused.size} apps not used for 30 days"), tr("합계 ${fmtBytes(unused.sumOf { it.total })} · 고른 앱은 하나씩 삭제 확인 창이 떠요", "${fmtBytes(unused.sumOf { it.total })} in total · Android asks for each selected app before uninstalling it")) {
                        BtnRow {
                            NowButton(tr("모두 고르기", "Select all")) { unused.forEach { sel[it.pkg] = true } }
                            NowButton(tr("고른 것 삭제 (${sel.count { it.value }})", "Uninstall selected (${sel.count { it.value }})"), primary = true, enabled = sel.any { it.value }) {
                                sel.filter { it.value }.keys.toList().forEach { c.go(uninstallIntent(it)) }; sel.clear()
                            }
                        }
                    }
                }
                items(unused, key = { it.pkg }) { a ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(sel[a.pkg] == true, { sel[a.pkg] = it })
                        Box(Modifier.weight(1f)) { RowItem(a.label, tr("마지막 사용 ${fmtAgo(a.lastUsed)} · 설치 ${fmtDate(a.installed)}", "Last used ${fmtAgo(a.lastUsed)} · installed ${fmtDate(a.installed)}"), fmtBytes(a.total), lead = { AppIcon(a.pkg) }) { sheet = a.pkg } }
                    }
                }
            }
            else -> {
                val f = Hub.flags
                val groups = Apps.PERMS.map { it.first } + listOf(tr("배터리 제한 없음", "Unrestricted battery"), tr("접근성 서비스", "Accessibility service"), tr("알림 읽기", "Notification access"), tr("기기 관리자", "Device admin"))
                item { Hint(tr("권한을 가진 사용자 앱 수예요. 눌러서 앱을 보고, 필요 없는 권한은 앱 정보에서 거두세요.", "Number of your apps that hold each permission. Tap to see them and take back what isn't needed in App info.")) }
                items(groups) { g ->
                    val members = apps.filter { !it.system && (g in it.perms || g in it.special) }.sortedBy { it.label }
                    NowCard {
                        RowItem(g, right = tr("${members.size}개", "${members.size}"), onClick = { openPerm = if (openPerm == g) null else g })
                        if (openPerm == g) members.forEach { a -> RowItem(a.label, a.pkg, lead = { AppIcon(a.pkg, 30.dp) }) { sheet = a.pkg } }
                    }
                }
                item {
                    BtnRow {
                        NowButton(tr("권한 관리자", "Permission manager")) { c.go(Intent("android.intent.action.MANAGE_PERMISSIONS"), Intent(android.provider.Settings.ACTION_PRIVACY_SETTINGS)) }
                        NowButton(tr("접근성", "Accessibility")) { c.go(Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                        NowButton(tr("알림 읽기", "Notification access")) { c.go(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                    }
                }
                if (f == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            }
        }
    }
    sheet?.let { AppSheet(it) { sheet = null } }
}
