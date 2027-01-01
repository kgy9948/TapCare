package com.namulabs.tasknow

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons as MIcons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Visibility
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
        item { Choice(listOf(tr("요약", "Overview"), tr("정리", "Clean up"), tr("큰 파일", "Large files"), tr("중복", "Duplicates"), tr("폴더", "Folders"), tr("휴지통", "Trash")), mode) { mode = it; sel.clear(); cleanCat = -1 } }
        if (!filesOk) { item { NeedAccess(tr("모든 파일 접근 허용", "Allow all files access"), tr("사진 · 동영상 · 받은 파일을 포함해 전체 저장 공간을 살펴보려면 필요해요. TapCare 는 인터넷 권한이 없어 파일이 밖으로 나가지 않아요.", "Needed to look through the whole storage, including photos, videos and downloads. TapCare has no internet permission, so no file leaves the phone."), tr("허용하러 가기", "Allow")) { c.go(Access.filesIntent()) } }; }
        if (Hub.scanCount >= 0) item { NowCard(tr("살펴보는 중…", "Looking through files…"), tr("파일 ${Hub.scanCount}개", "${Hub.scanCount} files")) { LinearProgressIndicator(Modifier.fillMaxWidth()) } }
        val r = Hub.scan
        when (mode) {
            0 -> summary(r)
            1 -> if (r != null) {
                val cats = listOf(tr("빈 폴더", "Empty folders") to emptyList<FEntry>(), tr("썸네일 캐시", "Thumbnail cache") to Scanner.thumbnails(r), tr("임시 · 로그 · 덜 받은 파일", "Temporary · logs · partial downloads") to Scanner.temp(r),
                    tr("설치 파일 (APK)", "Installers (APK)") to Scanner.apks(r), tr("90일 넘은 받은 파일", "Downloads older than 90 days") to Scanner.oldDownloads(r), tr("1년 넘게 안 바뀐 큰 파일", "Large files unchanged for a year") to Scanner.old(r),
                    tr("스크린샷 · 화면 녹화", "Screenshots · screen recordings") to Scanner.screenshotsAndRecordings(r))
                if (cleanCat < 0) {
                    item { Hint(tr("지우기 전에 목록을 열어 확인하세요. 기본은 TapCare 휴지통으로 옮겨서 30일 안에 되돌릴 수 있어요.", "Open a list and check it before deleting. By default files go to the TapCare trash and can be restored for 30 days.")) }
                    items(cats.indices.toList()) { i ->
                        val (name, l) = cats[i]
                        val live = l.filter { Hub.gone[it.file.path] != true }
                        val (cnt, sz) = if (i == 0) r.emptyDirs.count { Hub.gone[it.path] != true } to 0L else live.size to live.sumOf { it.size }
                        NowCard { RowItem(name, tr("${cnt}개", "${cnt}"), if (i == 0) "" else fmtBytes(sz)) { cleanCat = i; sel.clear() } }
                    }
                } else {
                    item { BtnRow { NowButton(tr("← 정리 목록", "← Clean-up list")) { cleanCat = -1; sel.clear() } } }
                    if (cleanCat == 0) emptyDirs(r, sel)
                    else fileList(cats[cleanCat].second.take(500), sel, preselect = cleanCat in 1..2)
                }
            }
            2 -> if (r != null) fileList(Scanner.large(r), sel, title = tr("10 MB 이상 큰 파일", "Large files over 10 MB"))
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
        NowCard(tr("내장 저장 공간", "Internal storage"), trailing = { if (r != null && Hub.scanCount < 0) NowButton(tr("다시 살펴보기", "Look again")) { Hub.scan = null; Hub.scanFiles(c) } }) {
            if (total > 0) {
                KV(tr("사용 중", "In use"), "${fmtBytes(used)} / ${fmtBytes(total)}"); KV(tr("남은 공간", "Free space"), fmtBytes(Hub.storeFree), if (Hub.storeFree < total / 10) p.danger else null)
                val appsB = Hub.apps?.sumOf { it.total } ?: 0L
                val kinds = r?.byKind ?: emptyMap()
                val parts = ArrayList<Pair<Float, Color>>()
                parts += appsB.toFloat() to p.accent
                Kind.entries.forEachIndexed { i, k -> parts += (kinds[k]?.first ?: 0L).toFloat() to KIND_COLORS[i] }
                val other = (used - appsB - kinds.values.sumOf { it.first }).coerceAtLeast(0)
                parts += other.toFloat() to p.sub.copy(alpha = 0.5f); parts += Hub.storeFree.toFloat() to Color.Transparent
                SegBar(parts, 14.dp)
                Spacer(Modifier.height(4.dp))
                Legend(p.accent, tr("앱 (설치 + 데이터)  ${fmtBytes(appsB)}", "Apps (installed + data)  ${fmtBytes(appsB)}"))
                Kind.entries.forEachIndexed { i, k -> kinds[k]?.let { (b, n) -> Legend(KIND_COLORS[i], tr("${k.ko}  ${fmtBytes(b)} · ${n}개", "${k.ko}  ${fmtBytes(b)} · ${n}")) } }
                Legend(p.sub.copy(alpha = 0.5f), tr("시스템 · 기타  ${fmtBytes(other)}", "System · other  ${fmtBytes(other)}"))
                r?.let { Hint(tr("파일 ${it.all.size}개를 ${f1(it.ms / 1000.0)}초 만에 살펴봤어요. Android/data 안은 Android 가 막아서 앱 크기에 들어가요.", "Looked through ${it.all.size} files in ${f1(it.ms / 1000.0)} s. Android blocks Android/data, so it counts towards app sizes.")) }
            }
            BtnRow { NowButton(tr("시스템 저장 공간", "System storage settings")) { c.go(Intent(android.provider.Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) } }
        }
    }
    item {
        val c = LocalContext.current
        var sheet by remember { mutableStateOf<String?>(null) }
        val top = Hub.apps?.sortedByDescending { it.total }?.take(8) ?: return@item
        NowCard(tr("가장 무거운 앱", "Largest apps")) {
            val mx = top.firstOrNull()?.total?.coerceAtLeast(1) ?: 1
            top.forEach { a -> RowItem(a.label, tr("데이터 ${fmtBytes(a.dataB)} · 캐시 ${fmtBytes(a.cacheB)}", "Data ${fmtBytes(a.dataB)} · cache ${fmtBytes(a.cacheB)}"), fmtBytes(a.total), lead = { AppIcon(a.pkg, 30.dp) }, frac = a.total.toFloat() / mx) { sheet = a.pkg } }
            Hint(tr("캐시는 앱 정보 › 저장 공간 › '캐시 지우기'로 비울 수 있어요 (Android 가 다른 앱 캐시를 대신 지우는 걸 막아 둠).", "Clear a cache in App info › Storage › Clear cache (Android does not let other apps clear it)."))
        }
        sheet?.let { AppSheet(it) { sheet = null } }
    }
    item {
        val top = r?.let { Scanner.large(it).filter { f -> Hub.gone[f.file.path] != true }.take(6) } ?: return@item
        NowCard(tr("가장 큰 파일", "Largest files")) { top.forEach { f -> RowItem(f.name, f.file.parent?.removePrefix(Scanner.ROOT.path), fmtBytes(f.size)) } }
    }
}

/** 고를 수 있는 파일 목록 + 지우기 */
private fun LazyListScope.fileList(src: List<FEntry>, sel: SnapshotStateMap<String, Boolean>, title: String? = null, preselect: Boolean = false,
                                   groups: List<List<FEntry>>? = null) {
    val list = src.filter { Hub.gone[it.file.path] != true }
    item {
        val c = LocalContext.current
        if (preselect) LaunchedEffect(src) { if (sel.isEmpty()) list.forEach { sel[it.file.path] = true } }
        val chosen = list.filter { sel[it.file.path] == true }
        var ask by remember { mutableStateOf(false) }
        NowCard(title ?: tr("${list.size}개 · ${fmtBytes(list.sumOf { it.size })}", "${list.size} files · ${fmtBytes(list.sumOf { it.size })}"), if (title != null) tr("${list.size}개 · ${fmtBytes(list.sumOf { it.size })}", "${list.size} files · ${fmtBytes(list.sumOf { it.size })}") else null) {
            BtnRow {
                // 중복 목록에서는 원본까지 한꺼번에 고르지 않게 '모두 고르기' 없이 풀기만
                if (groups != null) NowButton(tr("모두 풀기", "Select none"), enabled = chosen.isNotEmpty()) { sel.clear() }
                else NowButton(if (chosen.size == list.size && list.isNotEmpty()) tr("모두 풀기", "Select none") else tr("모두 고르기", "Select all")) {
                    if (chosen.size == list.size) sel.clear() else list.forEach { sel[it.file.path] = true } }
                NowButton(tr("지우기 ${chosen.size}개 · ${fmtBytes(chosen.sumOf { it.size })}", "Delete ${chosen.size} · ${fmtBytes(chosen.sumOf { it.size })}"), primary = true, enabled = chosen.isNotEmpty()) { ask = true }
            }
        }
        if (ask) ConfirmDelete(chosen.size, chosen.sumOf { it.size }, { ask = false }) {
            ask = false
            Hub.scope.launch {
                var kept = 0
                val said = try {
                    // 중복: 지우기 직전에 남는 사본과 내용을 다시 견주고, 마지막 한 벌은 남긴다
                    val files = if (groups == null) chosen.map { it.file } else {
                        val want = chosen.mapTo(HashSet()) { it.file.path }
                        groups.flatMap { g -> Copies.mayGo(g.map { it.file }, want, Scanner.keeper(g).file) }.also { kept = chosen.size - it.size }
                    }
                    val r = Trash.remove(c, files)
                    r.gone.forEach { Hub.gone[it] = true }; chosen.forEach { sel.remove(it.file.path) }
                    tr("${r.gone.size}개 · ${fmtBytes(r.bytes)} 정리했어요", "Cleaned up ${r.gone.size} files · ${fmtBytes(r.bytes)}") +
                        (if (r.failed > 0) tr(" · ${r.failed}개는 못 지웠어요", " · ${r.failed} could not be deleted") else "") +
                        (if (kept > 0) tr(" · ${kept}개는 마지막 한 벌이거나 내용이 바뀌어 남겼어요", " · kept $kept: last copy or changed since") else "")
                } catch (e: Exception) { tr("지우지 못했어요. 폰의 남은 공간을 확인해 주세요.", "Nothing was deleted. Please check the free space on the phone.") }
                Hub.trash = Trash.list(c); Hub.loadStorage(c)
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { c.toast(said) }
            }
        }
    }
    items(list, key = { it.file.path }) { f ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(sel[f.file.path] == true, { sel[f.file.path] = it })
            Box(Modifier.weight(1f)) {
                RowItem(f.name, (f.file.parent?.removePrefix(Scanner.ROOT.path)?.ifEmpty { "/" } ?: "") + " · " + fmtDate(f.mtime), fmtBytes(f.size)) {
                    sel[f.file.path] = sel[f.file.path] != true }
            }
            val c = LocalContext.current
            IconButton({ Peek.open(c, f.file) }) { Icon(MIcons.Outlined.Visibility, tr("${f.name} 열어 보기", "Look at ${f.name}"), tint = LocalPal.current.sub) }
        }
    }
}

@Composable
private fun ConfirmDelete(n: Int, bytes: Long, dismiss: () -> Unit, ok: () -> Unit) {
    AlertDialog(onDismissRequest = dismiss, confirmButton = { TextButton(ok) { Text(if (Prefs.useTrash) tr("휴지통으로", "Move to trash") else tr("영구 삭제", "Delete forever")) } },
        dismissButton = { TextButton(dismiss) { Text(tr("취소", "Cancel")) } },
        title = { Text(tr("${n}개 · ${fmtBytes(bytes)} 지울까요?", "Delete ${n} files · ${fmtBytes(bytes)}?")) },
        text = { Text(if (Prefs.useTrash) tr("TapCare 휴지통으로 옮겨요. 30일 안에 되돌릴 수 있어요.", "They go to the TapCare trash and can be restored for 30 days.") else tr("휴지통을 쓰지 않도록 설정되어 있어서 바로 삭제돼요. 되돌릴 수 없어요.", "The trash is turned off in the settings, so they are deleted right away. This can't be undone.")) })
}

private fun LazyListScope.emptyDirs(r: ScanResult, sel: SnapshotStateMap<String, Boolean>) {
    val list = r.emptyDirs.filter { Hub.gone[it.path] != true }
    item {
        val c = LocalContext.current; var ask by remember { mutableStateOf(false) }
        NowCard(tr("빈 폴더 ${list.size}개", "${list.size} empty folders"), tr("파일이 하나도 없는 폴더예요 (빈 폴더만 든 것 포함). 숨김 폴더 · 기본 폴더는 제외", "Folders without a single file (also folders that only hold empty folders). Hidden and standard folders are left out")) {
            NowButton(tr("모두 지우기", "Delete all"), primary = true, enabled = list.isNotEmpty()) {
                ask = true
            }
        }
        if (ask) AlertDialog(onDismissRequest = { ask = false }, dismissButton = { TextButton({ ask = false }) { Text(tr("취소", "Cancel")) } },
            title = { Text(tr("빈 폴더 ${list.size}개를 지울까요?", "Delete ${list.size} empty folders?")) },
            text = { Text(tr("지우기 직전에 다시 확인해서, 그사이 파일이 생긴 폴더는 그대로 둬요.", "Each folder is checked again right before. Folders that got a file in the meantime stay.")) },
            confirmButton = { TextButton({
                ask = false
                Hub.scope.launch {
                    val r = Trash.remove(c, list); r.gone.forEach { Hub.gone[it] = true }
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { c.toast(tr("빈 폴더 ${r.gone.size}개를 지웠어요", "Deleted ${r.gone.size} empty folders") + if (r.failed > 0) tr(" · ${r.failed}개는 그대로", " · ${r.failed} left as they are") else "") }
                }
            }) { Text(tr("지우기", "Delete")) } })
    }
    items(list.take(500), key = { it.path }) { d -> RowItem(d.name, d.path.removePrefix(Scanner.ROOT.path)) }
}

private fun LazyListScope.dupes(sel: SnapshotStateMap<String, Boolean>) {
    val d = Hub.dupes
    if (d == null) {
        item {
            NowCard(tr("중복 파일 찾기", "Find duplicates"), tr("1 MB 이상 파일을 크기 → 앞뒤 일부 → 전체 내용(MD5) 순으로 비교해요. 사진 · 동영상이 많으면 몇 분 걸릴 수 있어요.", "Compares files over 1 MB by size, then by their beginning and end, then by full content (MD5). With many photos and videos it can take a few minutes.")) {
                if (Hub.dupProg >= 0f) LinearProgressIndicator({ Hub.dupProg }, Modifier.fillMaxWidth())
                else NowButton(tr("찾기 시작", "Start"), primary = true) { Hub.findDupes() }
            }
        }
        return
    }
    val groups = d.map { g -> g.filter { Hub.gone[it.file.path] != true } }.filter { it.size > 1 }
    val extra = groups.flatMap { g -> val k = Scanner.keeper(g); g.filter { it !== k } }
    item {
        NowCard(tr("중복 ${groups.size}묶음", "${groups.size} sets of duplicates"), tr("지울 수 있는 사본 ${extra.size}개 · ${fmtBytes(extra.sumOf { it.size })} · 카메라(DCIM) · 오래된 원본을 남기고 나머지를 골라 드려요", "${extra.size} copies can go · ${fmtBytes(extra.sumOf { it.size })} · keeps the one in the camera folder (DCIM) or the oldest and selects the rest")) {
            NowButton(tr("사본 자동 선택", "Select the copies")) { sel.clear(); extra.forEach { sel[it.file.path] = true } }
        }
    }
    fileList(groups.flatten().take(1000), sel, title = tr("중복 파일 전체", "All duplicate files"), groups = groups)
}

private fun LazyListScope.folder(d: DirNode, root: DirNode, go: (DirNode) -> Unit) {
    item {
        val p = LocalPal.current
        NowCard(if (d === root) tr("내장 저장 공간", "Internal storage") else d.name, tr("${fmtBytes(d.size)} · 파일 ${d.files}개 · 폴더 ${d.dirs}개 · 마지막 변경 ${fmtDate(d.newest)}", "${fmtBytes(d.size)} · ${d.files} files · ${d.dirs} folders · last change ${fmtDate(d.newest)}")) {
            if (d !== root) BtnRow {
                NowButton(tr("← 위로", "← Up")) { go(d.parent ?: root) }
                NowButton(tr("맨 위", "Top")) { go(root) }
            }
            Hint(d.file.path.removePrefix(Scanner.ROOT.path).ifEmpty { "/" })
        }
    }
    val mx = d.size.coerceAtLeast(1)
    items(d.children.filter { it.size > 0 || it.children.isNotEmpty() }, key = { it.file.path }) { ch ->
        RowItem(ch.name, tr("파일 ${ch.files}개 · ${(ch.size * 100 / mx)}%", "${ch.files} files · ${(ch.size * 100 / mx)}%"), fmtBytes(ch.size), lead = { Icon(MIcons.Outlined.Folder, null, tint = LocalPal.current.accent) },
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
        NowCard(tr("휴지통 ${t.size}개 · ${fmtBytes(t.sumOf { it.size })}", "Trash ${t.size} · ${fmtBytes(t.sumOf { it.size })}"), tr("30일이 지나면 자동으로 비워져요", "Emptied automatically after 30 days")) {
            BtnRow {
                NowButton(tr("되돌리기 ${chosen.size}개", "Restore ${chosen.size}"), enabled = chosen.isNotEmpty()) {
                    Hub.scope.launch {
                        val back = Trash.restore(c, chosen)
                        chosen.forEach { sel.remove(it.id) }; back.forEach { (t, at) -> if (at == t.orig) Hub.gone.remove(t.orig) }
                        Hub.trash = Trash.list(c)
                        val other = back.count { it.key.orig != it.value }
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { c.toast(tr("${back.size}개를 되돌렸어요", "Restored ${back.size}") +
                            (if (other > 0) tr(" · ${other}개는 같은 이름이 있어 새 이름으로", " · $other under a new name, the old one was taken") else "") +
                            (if (back.size < chosen.size) tr(" · ${chosen.size - back.size}개는 못 되돌렸어요", " · ${chosen.size - back.size} could not be restored") else "")) }
                    } }
                NowButton(tr("모두 고르기", "Select all")) { t.forEach { sel[it.id] = true } }
                NowButton(tr("휴지통 비우기", "Empty trash"), primary = true, enabled = t.isNotEmpty()) { ask = true }
            }
        }
        if (ask) AlertDialog(onDismissRequest = { ask = false },
            confirmButton = { TextButton({ ask = false; Hub.scope.launch { Trash.purge(c, t); Hub.trash = Trash.list(c); Hub.loadStorage(c) } }) { Text(tr("영구 삭제", "Delete forever")) } },
            dismissButton = { TextButton({ ask = false }) { Text(tr("취소", "Cancel")) } },
            title = { Text(tr("휴지통을 비울까요?", "Empty the trash?")) }, text = { Text(tr("${t.size}개 · ${fmtBytes(t.sumOf { it.size })} 를 영구 삭제해요. 되돌릴 수 없어요.", "${t.size} files · ${fmtBytes(t.sumOf { it.size })} will be deleted forever. This can't be undone.")) })
    }
    items(Hub.trash, key = { it.id }) { t ->
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(sel[t.id] == true, { sel[t.id] = it })
            Box(Modifier.weight(1f)) { RowItem(File(t.orig).name, t.orig.removePrefix(Scanner.ROOT.path) + " · " + fmtAgo(t.time), fmtBytes(t.size)) { sel[t.id] = sel[t.id] != true } }
        }
    }
}
