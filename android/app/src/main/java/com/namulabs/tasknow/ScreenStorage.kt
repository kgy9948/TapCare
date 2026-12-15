package com.namulabs.tasknow

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons as MIcons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.io.File

private val KIND_COLORS = listOf(0xFF4C8DF6, 0xFFE8505B, 0xFFB15CE0, 0xFF2EB67D, 0xFFF2A33A, 0xFF7ED321, 0xFF9AA0AE).map { Color(it) }

@Composable
fun StorageScreen() {
    val c = LocalContext.current; val p = LocalPal.current
    var mode by rememberSaveable { mutableIntStateOf(0) }
    val filesOk = remember(Hub.tick) { Access.files() }
    LaunchedEffect(Hub.tick) { Hub.loadStorage(c); if (filesOk && Hub.scan == null) Hub.scanFiles(c); Hub.loadApps(c) }
    var cleanCat by rememberSaveable { mutableIntStateOf(-1) }
    var dir by remember { mutableStateOf<DirNode?>(null) }
    val sel = remember { mutableStateMapOf<String, Boolean>() }
    Page {
        item { Choice(listOf("요약", "정리", "큰 파일", "중복", "폴더", "휴지통"), mode) { mode = it; sel.clear(); cleanCat = -1 } }
        if (!filesOk) { item { NeedAccess("모든 파일 접근 허용", "사진 · 동영상 · 받은 파일을 포함해 전체 저장 공간을 살펴보려면 필요해요. TaskNow 는 인터넷 권한이 없어 파일이 밖으로 나가지 않아요.", "허용하러 가기") { c.go(Access.filesIntent()) } }; }
        if (Hub.scanCount >= 0) item { NowCard("살펴보는 중…", "파일 ${Hub.scanCount}개") { LinearProgressIndicator(Modifier.fillMaxWidth()) } }
        val r = Hub.scan
        when (mode) {
            0 -> summary(r)
            1 -> if (r != null) {
                val cats = listOf("빈 폴더" to emptyList<FEntry>(), "썸네일 캐시" to Scanner.thumbnails(r), "임시 · 로그 · 덜 받은 파일" to Scanner.temp(r),
                    "설치 파일 (APK)" to Scanner.apks(r), "90일 넘은 받은 파일" to Scanner.oldDownloads(r), "1년 넘게 안 바뀐 큰 파일" to Scanner.old(r),
                    "스크린샷 · 화면 녹화" to Scanner.screenshotsAndRecordings(r))
                if (cleanCat < 0) {
                    item { Hint("지우기 전에 목록을 열어 확인하세요. 기본은 TaskNow 휴지통으로 옮겨서 30일 안에 되돌릴 수 있어요.") }
                    items(cats.indices.toList()) { i ->
                        val (name, l) = cats[i]
                        val live = l.filter { Hub.gone[it.file.path] != true }
                        val (cnt, sz) = if (i == 0) r.emptyDirs.count { Hub.gone[it.path] != true } to 0L else live.size to live.sumOf { it.size }
                        NowCard { RowItem(name, "${cnt}개", if (i == 0) "" else fmtBytes(sz)) { cleanCat = i; sel.clear() } }
                    }
                } else {
                    item { BtnRow { NowButton("← 정리 목록") { cleanCat = -1; sel.clear() } } }
                    if (cleanCat == 0) emptyDirs(r, sel)
                    else fileList(cats[cleanCat].second, sel, preselect = cleanCat in 1..2)
                }
            }
            2 -> if (r != null) fileList(Scanner.large(r), sel, title = "10 MB 이상 큰 파일")
            3 -> if (r != null) dupes(sel)
            4 -> if (r != null) folder(dir ?: r.root, r.root) { dir = it }
            else -> trash(sel)
        }
    }
}

private fun LazyListScope.summary(r: ScanResult?) {
    item {
        val p = LocalPal.current; val c = LocalContext.current
        val total = Hub.storeTotal; val used = total - Hub.storeFree
        NowCard("내장 저장 공간", trailing = { if (r != null && Hub.scanCount < 0) NowButton("다시 살펴보기") { Hub.scan = null; Hub.scanFiles(c) } }) {
            if (total > 0) {
                KV("사용 중", "${fmtBytes(used)} / ${fmtBytes(total)}"); KV("남은 공간", fmtBytes(Hub.storeFree), if (Hub.storeFree < total / 10) p.danger else null)
                val appsB = Hub.apps?.sumOf { it.total } ?: 0L
                val kinds = r?.byKind ?: emptyMap()
                val parts = ArrayList<Pair<Float, Color>>()
                parts += appsB.toFloat() to p.accent
                Kind.entries.forEachIndexed { i, k -> parts += (kinds[k]?.first ?: 0L).toFloat() to KIND_COLORS[i] }
                val other = (used - appsB - kinds.values.sumOf { it.first }).coerceAtLeast(0)
                parts += other.toFloat() to p.sub.copy(alpha = 0.5f); parts += Hub.storeFree.toFloat() to Color.Transparent
                SegBar(parts, 14.dp)
                Spacer(Modifier.height(4.dp))
                Legend(p.accent, "앱 (설치 + 데이터)  ${fmtBytes(appsB)}")
                Kind.entries.forEachIndexed { i, k -> kinds[k]?.let { (b, n) -> Legend(KIND_COLORS[i], "${k.ko}  ${fmtBytes(b)} · ${n}개") } }
                Legend(p.sub.copy(alpha = 0.5f), "시스템 · 기타  ${fmtBytes(other)}")
                r?.let { Hint("파일 ${it.all.size}개를 ${f1(it.ms / 1000.0)}초 만에 살펴봤어요. Android/data 안은 Android 가 막아서 앱 크기에 들어가요.") }
            }
            BtnRow { NowButton("시스템 저장 공간") { c.go(Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) } }
        }
    }
    item {
        val c = LocalContext.current
        var sheet by remember { mutableStateOf<String?>(null) }
        val top = Hub.apps?.sortedByDescending { it.total }?.take(8) ?: return@item
        NowCard("가장 무거운 앱") {
            val mx = top.firstOrNull()?.total?.coerceAtLeast(1) ?: 1
            top.forEach { a -> RowItem(a.label, "데이터 ${fmtBytes(a.dataB)} · 캐시 ${fmtBytes(a.cacheB)}", fmtBytes(a.total), lead = { AppIcon(a.pkg, 30.dp) }, frac = a.total.toFloat() / mx) { sheet = a.pkg } }
            Hint("캐시는 앱 정보 › 저장 공간 › '캐시 지우기'로 비울 수 있어요 (Android 가 다른 앱 캐시를 대신 지우는 걸 막아 둠).")
        }
        sheet?.let { AppSheet(it) { sheet = null } }
    }
    item {
        val top = r?.let { Scanner.large(it).filter { f -> Hub.gone[f.file.path] != true }.take(6) } ?: return@item
        NowCard("가장 큰 파일") { top.forEach { f -> RowItem(f.name, f.file.parent?.removePrefix(Scanner.ROOT.path), fmtBytes(f.size)) } }
    }
}

/** 고를 수 있는 파일 목록 + 지우기 */
private fun LazyListScope.fileList(src: List<FEntry>, sel: SnapshotStateMap<String, Boolean>, title: String? = null, preselect: Boolean = false) {
    val list = src.filter { Hub.gone[it.file.path] != true }
    item {
        val c = LocalContext.current
        if (preselect) LaunchedEffect(src) { if (sel.isEmpty()) list.forEach { sel[it.file.path] = true } }
        val chosen = list.filter { sel[it.file.path] == true }
        var ask by remember { mutableStateOf(false) }
        NowCard(title ?: "${list.size}개 · ${fmtBytes(list.sumOf { it.size })}", if (title != null) "${list.size}개 · ${fmtBytes(list.sumOf { it.size })}" else null) {
            BtnRow {
                NowButton(if (chosen.size == list.size && list.isNotEmpty()) "모두 풀기" else "모두 고르기") {
                    if (chosen.size == list.size) sel.clear() else list.forEach { sel[it.file.path] = true } }
                NowButton("지우기 ${chosen.size}개 · ${fmtBytes(chosen.sumOf { it.size })}", primary = true, enabled = chosen.isNotEmpty()) { ask = true }
            }
        }
        if (ask) ConfirmDelete(chosen.size, chosen.sumOf { it.size }, { ask = false }) {
            ask = false
            Hub.scope.launch {
                val (n, b) = Trash.remove(c, chosen.map { it.file })
                chosen.forEach { Hub.gone[it.file.path] = true; sel.remove(it.file.path) }
                Hub.trash = Trash.list(c); Hub.loadStorage(c)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { c.toast("${n}개 · ${fmtBytes(b)} 정리했어요") }
            }
        }
    }
    items(list.take(500), key = { it.file.path }) { f ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(sel[f.file.path] == true, { sel[f.file.path] = it })
            Box(Modifier.weight(1f)) {
                RowItem(f.name, (f.file.parent?.removePrefix(Scanner.ROOT.path)?.ifEmpty { "/" } ?: "") + " · " + fmtDate(f.mtime), fmtBytes(f.size)) {
                    sel[f.file.path] = sel[f.file.path] != true }
            }
        }
    }
}

@Composable
private fun ConfirmDelete(n: Int, bytes: Long, dismiss: () -> Unit, ok: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, confirmButton = { TextButton(ok) { Text(if (Prefs.useTrash) "휴지통으로" else "영구 삭제") } },
        dismissButton = { TextButton(dismiss) { Text("취소") } },
        title = { Text("${n}개 · ${fmtBytes(bytes)} 지울까요?") },
        text = { Text(if (Prefs.useTrash) "TaskNow 휴지통으로 옮겨요. 30일 안에 되돌릴 수 있어요." else "휴지통을 쓰지 않도록 설정되어 있어서 바로 삭제돼요. 되돌릴 수 없어요.") })
}

private fun LazyListScope.emptyDirs(r: ScanResult, sel: SnapshotStateMap<String, Boolean>) {
    val list = r.emptyDirs.filter { Hub.gone[it.path] != true }
    item {
        val c = LocalContext.current
        NowCard("빈 폴더 ${list.size}개", "파일이 하나도 없는 폴더예요 (빈 폴더만 든 것 포함). 숨김 폴더 · 기본 폴더는 제외") {
            NowButton("모두 지우기", primary = true, enabled = list.isNotEmpty()) {
                Hub.scope.launch { Trash.remove(c, list); list.forEach { Hub.gone[it.path] = true } }
            }
        }
    }
    items(list.take(500), key = { it.path }) { d -> RowItem(d.name, d.path.removePrefix(Scanner.ROOT.path)) }
}

private fun LazyListScope.dupes(sel: SnapshotStateMap<String, Boolean>) {
    val d = Hub.dupes
    if (d == null) {
        item {
            NowCard("중복 파일 찾기", "1 MB 이상 파일을 크기 → 앞뒤 일부 → 전체 내용(MD5) 순으로 비교해요. 사진 · 동영상이 많으면 몇 분 걸릴 수 있어요.") {
                if (Hub.dupProg >= 0f) LinearProgressIndicator({ Hub.dupProg }, Modifier.fillMaxWidth())
                else NowButton("찾기 시작", primary = true) { Hub.findDupes() }
            }
        }
        return
    }
    val groups = d.map { g -> g.filter { Hub.gone[it.file.path] != true } }.filter { it.size > 1 }
    val extra = groups.flatMap { g -> val k = Scanner.keeper(g); g.filter { it !== k } }
    item {
        NowCard("중복 ${groups.size}묶음", "지울 수 있는 사본 ${extra.size}개 · ${fmtBytes(extra.sumOf { it.size })} · 카메라(DCIM) · 오래된 원본을 남기고 나머지를 골라 드려요") {
            NowButton("사본 자동 선택") { sel.clear(); extra.forEach { sel[it.file.path] = true } }
        }
    }
    fileList(groups.flatten(), sel, title = "중복 파일 전체")
}

private fun LazyListScope.folder(d: DirNode, root: DirNode, go: (DirNode) -> Unit) {
    item {
        val p = LocalPal.current
        NowCard(if (d === root) "내장 저장 공간" else d.name, "${fmtBytes(d.size)} · 파일 ${d.files}개 · 폴더 ${d.dirs}개 · 마지막 변경 ${fmtDate(d.newest)}") {
            if (d !== root) BtnRow {
                NowButton("← 위로") { go(d.parent ?: root) }
                NowButton("맨 위") { go(root) }
            }
            Hint(d.file.path.removePrefix(Scanner.ROOT.path).ifEmpty { "/" })
        }
    }
    val mx = d.size.coerceAtLeast(1)
    items(d.children.filter { it.size > 0 || it.children.isNotEmpty() }, key = { it.file.path }) { ch ->
        RowItem(ch.name, "파일 ${ch.files}개 · ${(ch.size * 100 / mx)}%", fmtBytes(ch.size), lead = { Icon(MIcons.Outlined.Folder, null, tint = LocalPal.current.accent) },
            frac = ch.size.toFloat() / mx) { go(ch) }
    }
    items(d.own.filter { Hub.gone[it.file.path] != true }.sortedByDescending { it.size }.take(100), key = { "f" + it.file.path }) { f ->
        RowItem(f.name, fmtDate(f.mtime), fmtBytes(f.size), lead = { Icon(MIcons.Outlined.InsertDriveFile, null, tint = LocalPal.current.sub) }, frac = f.size.toFloat() / mx)
    }
}

private fun LazyListScope.trash(sel: SnapshotStateMap<String, Boolean>) {
    item {
        val c = LocalContext.current
        LaunchedEffect(Unit) { Hub.trash = Trash.list(c) }
        val t = Hub.trash; val chosen = t.filter { sel[it.id] == true }
        var ask by remember { mutableStateOf(false) }
        NowCard("휴지통 ${t.size}개 · ${fmtBytes(t.sumOf { it.size })}", "30일이 지나면 자동으로 비워져요") {
            BtnRow {
                NowButton("되돌리기 ${chosen.size}개", enabled = chosen.isNotEmpty()) {
                    Hub.scope.launch { Trash.restore(c, chosen); chosen.forEach { Hub.gone.remove(it.orig); sel.remove(it.id) }; Hub.trash = Trash.list(c) } }
                NowButton("모두 고르기") { t.forEach { sel[it.id] = true } }
                NowButton("휴지통 비우기", primary = true, enabled = t.isNotEmpty()) { ask = true }
            }
        }
        if (ask) AlertDialog(onDismissRequest = { ask = false },
            confirmButton = { TextButton({ ask = false; Hub.scope.launch { Trash.purge(c, t); Hub.trash = Trash.list(c); Hub.loadStorage(c) } }) { Text("영구 삭제") } },
            dismissButton = { TextButton({ ask = false }) { Text("취소") } },
            title = { Text("휴지통을 비울까요?") }, text = { Text("${t.size}개 · ${fmtBytes(t.sumOf { it.size })} 를 영구 삭제해요. 되돌릴 수 없어요.") })
    }
    items(Hub.trash, key = { it.id }) { t ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(sel[t.id] == true, { sel[t.id] = it })
            Box(Modifier.weight(1f)) { RowItem(File(t.orig).name, t.orig.removePrefix(Scanner.ROOT.path) + " · " + fmtAgo(t.time), fmtBytes(t.size)) { sel[t.id] = sel[t.id] != true } }
        }
    }
}
