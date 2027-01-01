package com.namulabs.tasknow

import android.os.Environment
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

class DirNode(val file: File, val parent: DirNode?) {
    var size = 0L; var files = 0; var dirs = 0; var newest = 0L
    /** 안을 다 볼 수 있었는지 (못 본 폴더를 빈 폴더로 세지 않게) */
    var seen = true
    val children = ArrayList<DirNode>(); val own = ArrayList<FEntry>()
    val name: String get() = file.name
}
class FEntry(val file: File, val size: Long, val mtime: Long) {
    val name: String get() = file.name
    val ext: String get() = file.name.substringAfterLast('.', "").lowercase()
}

enum class Kind(private val k: String, private val e: String) {
    IMAGE("사진", "Photos"), VIDEO("동영상", "Videos"), AUDIO("음악 · 녹음", "Music · recordings"), DOC("문서", "Documents"),
    ARCHIVE("압축 파일", "Archives"), APK("설치 파일(APK)", "Installers (APK)"), OTHER("기타", "Other");
    val ko: String get() = tr(k, e)
}

fun kindOf(ext: String) = when (ext) {
    "jpg", "jpeg", "png", "heic", "heif", "webp", "gif", "bmp", "dng", "raw", "avif" -> Kind.IMAGE
    "mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "ts", "wmv" -> Kind.VIDEO
    "mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "amr", "wma", "mid" -> Kind.AUDIO
    "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "hwp", "hwpx", "txt", "md", "csv", "rtf", "odt", "epub", "json", "xml", "html" -> Kind.DOC
    "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "alz", "egg" -> Kind.ARCHIVE
    "apk", "apks", "xapk", "apkm", "aab" -> Kind.APK
    else -> Kind.OTHER
}

class ScanResult(val root: DirNode, val all: List<FEntry>, val emptyDirs: List<File>, val ms: Long) {
    val byKind: Map<Kind, Pair<Long, Int>> by lazy {
        all.groupBy { kindOf(it.ext) }.mapValues { (_, l) -> l.sumOf { it.size } to l.size }
    }
}

object Scanner {
    val ROOT: File get() = Environment.getExternalStorageDirectory()
    private val TOP_KEEP = setOf("DCIM", "Download", "Pictures", "Music", "Movies", "Documents", "Alarms", "Notifications", "Ringtones",
        "Podcasts", "Audiobooks", "Recordings", "Android")

    fun scan(from: File = ROOT, progress: (Int) -> Unit): ScanResult {
        val t0 = System.currentTimeMillis(); val root = DirNode(from, null); val order = ArrayList<DirNode>(); val all = ArrayList<FEntry>(); val stack = ArrayDeque<DirNode>()
        stack.add(root); var n = 0
        while (stack.isNotEmpty()) {
            val d = stack.removeLast(); order += d
            val path = d.file.absolutePath
            if (path.endsWith("/Android/data") || path.endsWith("/Android/obb") || d.file.name == Trash.DIR) { d.seen = false; continue }
            val list = d.file.listFiles(); if (list == null) { d.seen = false; continue }
            for (f in list) {
                if (f.isDirectory) { val c = DirNode(f, d); d.children += c; stack.add(c) }
                else { val e = FEntry(f, f.length(), f.lastModified()); d.own += e; all += e; if (++n % 2000 == 0) progress(n) }
            }
        }
        // 크기 합산: 만난 순서를 거꾸로 (아래 폴더부터). 아주 깊은 폴더에서도 멈추지 않게 재귀 없이
        for (d in order.asReversed()) {
            var s = 0L; var fc = d.own.size; var dc = d.children.size; var nw = d.own.maxOfOrNull { it.mtime } ?: 0L; var sure = d.seen
            for (x in d.own) s += x.size
            for (c in d.children) { s += c.size; fc += c.files; dc += c.dirs; nw = maxOf(nw, c.newest); sure = sure && c.seen }
            d.size = s; d.files = fc; d.dirs = dc; d.newest = nw; d.seen = sure; d.children.sortByDescending { it.size }
        }
        val empty = ArrayList<File>(); val look = ArrayDeque<DirNode>(); look.add(root)
        while (look.isNotEmpty()) {
            val d = look.removeLast(); val top = d === root
            for (c in d.children) {
                if (c.files > 0 || !c.seen) look.add(c)
                else if (!(top && c.name in TOP_KEEP) && !c.name.startsWith(".") && !c.file.absolutePath.contains("/Android/")) empty += c.file
            }
        }
        return ScanResult(root, all, empty, System.currentTimeMillis() - t0)
    }

    // ----- 정리할 만한 것 -----
    fun thumbnails(r: ScanResult) = r.all.filter { it.file.parentFile?.name == ".thumbnails" || it.file.absolutePath.contains("/.thumbnails/") }
    /** 하루가 안 지난 것은 뺀다: 지금 받고 있거나 쓰고 있을 수 있음 */
    fun temp(r: ScanResult) = r.all.filter { System.currentTimeMillis() - it.mtime > 86_400_000L }.filter { it.ext in setOf("tmp", "temp", "log", "part", "crdownload", "partial") || it.name.startsWith("~$") || it.name == ".DS_Store" || it.name == "Thumbs.db" }
    fun apks(r: ScanResult) = r.all.filter { kindOf(it.ext) == Kind.APK }
    fun oldDownloads(r: ScanResult, days: Int = 90) = r.all.filter {
        it.file.absolutePath.contains("/Download/") && System.currentTimeMillis() - it.mtime > days * 86_400_000L }
    fun large(r: ScanResult, min: Long = 10L shl 20) = r.all.filter { it.size >= min }.sortedByDescending { it.size }.take(400)
    fun old(r: ScanResult, days: Int = 365, min: Long = 5L shl 20) = r.all.filter { it.size >= min && System.currentTimeMillis() - it.mtime > days * 86_400_000L }.sortedByDescending { it.size }.take(400)
    fun screenshotsAndRecordings(r: ScanResult) = r.all.filter { val p = it.file.absolutePath; p.contains("/Screenshots/") || p.contains("/Screen recordings/") || p.contains("/ScreenRecorder/") }

    // ----- 중복: 크기 → 앞뒤 64KB → 전체 MD5 -----
    fun duplicates(r: ScanResult, min: Long = 1L shl 20, progress: (Float) -> Unit): List<List<FEntry>> {
        val bySize = r.all.filter { it.size >= min }.groupBy { it.size }.values.filter { it.size > 1 }
        val out = ArrayList<List<FEntry>>(); var i = 0
        for (g in bySize) {
            progress(i++.toFloat() / bySize.size.coerceAtLeast(1))
            val quick = g.groupBy { partial(it.file) }.filterKeys { it != null }.values.filter { it.size > 1 }
            for (q in quick) out += q.groupBy { full(it.file) }.filterKeys { it != null }.values.filter { it.size > 1 }
        }
        progress(1f)
        return out.sortedByDescending { it[0].size * (it.size - 1) }
    }
    private fun hex(b: ByteArray) = b.joinToString("") { "%02x".format(it) }
    private fun partial(f: File): String? = try {
        RandomAccessFile(f, "r").use { raf ->
            val md = MessageDigest.getInstance("MD5"); val buf = ByteArray(65536); val len = raf.length()
            var n = raf.read(buf); if (n > 0) md.update(buf, 0, n)
            if (len > 131072) { raf.seek(len - 65536); n = raf.read(buf); if (n > 0) md.update(buf, 0, n) }
            hex(md.digest())
        }
    } catch (_: Exception) { null }
    private fun full(f: File): String? = try {
        FileInputStream(f).use { s -> val md = MessageDigest.getInstance("MD5"); val buf = ByteArray(1 shl 18)
            while (true) { val n = s.read(buf); if (n <= 0) break; md.update(buf, 0, n) }; hex(md.digest()) }
    } catch (_: Exception) { null }

    /** 중복 묶음에서 남길 것: 카메라(DCIM) · 짧은 경로 · 오래된 것을 우선 */
    fun keeper(g: List<FEntry>) = g.minWith(compareBy<FEntry>({ if (it.file.absolutePath.contains("/DCIM/")) 0 else 1 },
        { if (it.file.absolutePath.contains("/Download/")) 1 else 0 }, { it.mtime }, { it.file.absolutePath.length }))
}
