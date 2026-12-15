package com.namulabs.tasknow

import android.content.Context
import android.media.MediaScannerConnection
import android.os.Environment
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

class DirNode(val file: File, val parent: DirNode?) {
    var size = 0L; var files = 0; var dirs = 0; var newest = 0L
    val children = ArrayList<DirNode>(); val own = ArrayList<FEntry>()
    val name: String get() = file.name
}
class FEntry(val file: File, val size: Long, val mtime: Long) {
    val name: String get() = file.name
    val ext: String get() = file.name.substringAfterLast('.', "").lowercase()
}

enum class Kind(val ko: String) { IMAGE("사진"), VIDEO("동영상"), AUDIO("음악 · 녹음"), DOC("문서"), ARCHIVE("압축 파일"), APK("설치 파일(APK)"), OTHER("기타") }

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

    fun scan(progress: (Int) -> Unit): ScanResult {
        val t0 = System.currentTimeMillis(); val root = DirNode(ROOT, null); val all = ArrayList<FEntry>(); val stack = ArrayDeque<DirNode>()
        stack.add(root); var n = 0
        while (stack.isNotEmpty()) {
            val d = stack.removeLast()
            val path = d.file.absolutePath
            if (path.endsWith("/Android/data") || path.endsWith("/Android/obb") || d.file.name == Trash.DIR) continue
            val list = d.file.listFiles() ?: continue
            for (f in list) {
                if (f.isDirectory) { val c = DirNode(f, d); d.children += c; stack.add(c) }
                else { val e = FEntry(f, f.length(), f.lastModified()); d.own += e; all += e; if (++n % 2000 == 0) progress(n) }
            }
        }
        // 크기 합산 (깊은 곳부터)
        fun sum(d: DirNode) {
            var s = 0L; var fc = d.own.size; var dc = d.children.size; var nw = d.own.maxOfOrNull { it.mtime } ?: 0L
            for (x in d.own) s += x.size
            for (c in d.children) { sum(c); s += c.size; fc += c.files; dc += c.dirs; nw = maxOf(nw, c.newest) }
            d.size = s; d.files = fc; d.dirs = dc; d.newest = nw; d.children.sortByDescending { it.size }
        }
        sum(root)
        val empty = ArrayList<File>()
        fun findEmpty(d: DirNode) {
            for (c in d.children) {
                val top = d === root
                if (c.files == 0 && !(top && c.name in TOP_KEEP) && !c.name.startsWith(".") && !c.file.absolutePath.contains("/Android/")) empty += c.file
                else if (c.files > 0) findEmpty(c)
            }
        }
        findEmpty(root)
        return ScanResult(root, all, empty, System.currentTimeMillis() - t0)
    }

    // ----- 정리할 만한 것 -----
    fun thumbnails(r: ScanResult) = r.all.filter { it.file.parentFile?.name == ".thumbnails" || it.file.absolutePath.contains("/.thumbnails/") }
    fun temp(r: ScanResult) = r.all.filter { it.ext in setOf("tmp", "temp", "log", "part", "crdownload", "partial") || it.name.startsWith("~$") || it.name == ".DS_Store" || it.name == "Thumbs.db" }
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

// ---------- 휴지통 (같은 저장소 안에서 이동만 하므로 빠름 · 30일 뒤 자동 비움) ----------
class TrashItem(val id: String, val orig: String, val path: String, val size: Long, val time: Long)

object Trash {
    const val DIR = ".TaskNowTrash"
    private val base get() = File(Scanner.ROOT, DIR)
    private fun index(c: Context) = File(c.filesDir, "trash.json")

    @Synchronized fun list(c: Context): List<TrashItem> = try {
        val a = JSONArray(index(c).readText())
        (0 until a.length()).map { a.getJSONObject(it) }.map { TrashItem(it.getString("id"), it.getString("orig"), it.getString("path"), it.getLong("size"), it.getLong("time")) }
            .filter { File(it.path).exists() }
    } catch (_: Exception) { emptyList() }

    @Synchronized private fun save(c: Context, l: List<TrashItem>) {
        val a = JSONArray(); l.forEach { a.put(JSONObject().put("id", it.id).put("orig", it.orig).put("path", it.path).put("size", it.size).put("time", it.time)) }
        index(c).writeText(a.toString())
    }

    /** 지우기: 휴지통 사용이면 옮기고, 아니면 바로 삭제. 돌려주는 값 = 처리한 개수, 바이트 */
    fun remove(c: Context, files: List<File>): Pair<Int, Long> {
        var n = 0; var bytes = 0L; val add = ArrayList<TrashItem>(); val scan = ArrayList<String>()
        if (Prefs.useTrash) base.mkdirs().also { File(base, ".nomedia").createNewFile() }
        for (f in files) {
            val sz = if (f.isFile) f.length() else 0L
            if (f.isDirectory) { if (f.deleteRecursively()) n++; continue }
            if (Prefs.useTrash) {
                val id = System.nanoTime().toString(36); val dest = File(base, id + "_" + f.name)
                if (f.renameTo(dest)) { add += TrashItem(id, f.absolutePath, dest.absolutePath, sz, System.currentTimeMillis()); n++; bytes += sz; scan += f.absolutePath }
            } else if (f.delete()) { n++; bytes += sz; scan += f.absolutePath }
        }
        if (add.isNotEmpty()) save(c, list(c) + add)
        if (scan.isNotEmpty()) MediaScannerConnection.scanFile(c, scan.toTypedArray(), null, null)
        return n to bytes
    }

    fun restore(c: Context, items: List<TrashItem>): Int {
        var n = 0; val ids = HashSet<String>(); val scan = ArrayList<String>()
        for (t in items) {
            var dest = File(t.orig); dest.parentFile?.mkdirs()
            if (dest.exists()) dest = File(dest.parentFile, dest.nameWithoutExtension + " (복원)." + dest.extension)
            if (File(t.path).renameTo(dest)) { n++; ids += t.id; scan += dest.absolutePath }
        }
        save(c, list(c).filter { it.id !in ids })
        if (scan.isNotEmpty()) MediaScannerConnection.scanFile(c, scan.toTypedArray(), null, null)
        return n
    }

    fun purge(c: Context, items: List<TrashItem>): Long {
        var b = 0L; val ids = HashSet<String>()
        for (t in items) if (File(t.path).delete() || !File(t.path).exists()) { b += t.size; ids += t.id }
        save(c, list(c).filter { it.id !in ids }); return b
    }

    fun purgeOld(c: Context) { if (Access.files()) purge(c, list(c).filter { System.currentTimeMillis() - it.time > 30L * 86_400_000 }) }
}
