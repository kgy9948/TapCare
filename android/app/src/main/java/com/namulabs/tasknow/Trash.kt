package com.namulabs.tasknow

import android.content.Context
import android.media.MediaScannerConnection
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/** 글 · 목록 파일을 통째로 바꿔 쓴다: 옆에 다 쓴 뒤 이름을 바꾸므로 중간에 꺼지거나 공간이 모자라도 옛 내용이 남는다 */
fun writeSafely(f: File, text: String) {
    val tmp = File(f.parentFile, f.name + ".tmp")
    try {
        FileOutputStream(tmp).use { it.write(text.toByteArray()); it.flush(); runCatching { it.fd.sync() } }
        java.nio.file.Files.move(tmp.toPath(), f.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    } finally { tmp.delete() }
}

class TrashItem(val id: String, val orig: String, val path: String, val size: Long, val time: Long)

/**
 * 휴지통의 규칙 (Android 와 무관 — 단위 시험). 같은 저장소 안에서 이름만 바꿔 옮기므로 빠르다.
 * 옮기기 전에 먼저 목록에 적는다 → 옮기다가 꺼져도 되돌릴 곳을 안다. 목록이 깨졌거나 앱을 다시 설치했으면
 * 휴지통 폴더에 남은 파일을 찾아 다시 보여 준다 (원래 자리를 모르면 [lost] 로 되돌림).
 */
class TrashBox(private val base: File, private val index: File, private val lost: File,
               private val ready: () -> Boolean = { true }, private val now: () -> Long = System::currentTimeMillis) {
    /** gone = 정말로 사라진 경로 · failed = 못 지운 개수 */
    class Done(val gone: List<String>, val bytes: Long, val failed: Int)
    private var seq = 0

    private fun read(): List<TrashItem> = try {
        val a = JSONArray(index.readText())
        (0 until a.length()).mapNotNull { i -> runCatching { val o = a.getJSONObject(i)
            TrashItem(o.getString("id"), o.getString("orig"), o.getString("path"), o.getLong("size"), o.getLong("time")) }.getOrNull() }
            .filter { File(it.path).parentFile == base }
    } catch (_: Exception) { emptyList() }

    private fun write(l: List<TrashItem>) {
        // 저장소를 볼 수 없을 때(권한을 거둠 · 아직 안 붙음)는 파일이 없어 보여도 목록에서 빼지 않는다
        val look = ready() && base.isDirectory
        val a = JSONArray()
        l.forEach { if (!look || File(it.path).exists() || File(it.orig).exists())
            a.put(JSONObject().put("id", it.id).put("orig", it.orig).put("path", it.path).put("size", it.size).put("time", it.time)) }
        writeSafely(index, a.toString())
    }

    @Synchronized fun list(): List<TrashItem> {
        if (!ready()) return emptyList()
        val l = read(); val known = l.mapTo(HashSet()) { it.path }
        val found = base.listFiles().orEmpty().filter { it.isFile && it.name != ".nomedia" && it.path !in known }
            .map { TrashItem(it.name.substringBefore('_') + "x" + seq++, File(lost, it.name.substringAfter('_').ifEmpty { it.name }).path, it.path, it.length(), now()) }
        if (found.isNotEmpty()) runCatching { write(l + found) }
        return (l + found).filter { File(it.path).exists() }
    }

    /** 지우기: 휴지통 사용이면 옮기고, 아니면 바로 삭제. 폴더는 정말 빈 것만. 목록을 적지 못하면(공간 부족) 아무것도 옮기지 않고 예외 */
    @Synchronized fun remove(files: List<File>, useTrash: Boolean): Done {
        val gone = ArrayList<String>(); var bytes = 0L; var failed = 0
        for (d in files) if (d.isDirectory) { if (removeEmpty(d)) gone += d.path else failed++ }
        val real = files.filter { it.isFile }
        if (!useTrash) {
            for (f in real) { val n = f.length(); if (f.delete()) { gone += f.path; bytes += n } else failed++ }
            return Done(gone, bytes, failed)
        }
        if (real.isEmpty()) return Done(gone, bytes, failed)
        base.mkdirs(); runCatching { File(base, ".nomedia").createNewFile() }
        val plan = real.map { f ->
            val id = System.nanoTime().toString(36) + (seq++).toString(36)
            f to TrashItem(id, f.absolutePath, File(base, shortName(id + "_", f.name)).path, f.length(), now())
        }
        val old = read()
        write(old + plan.map { it.second })
        val ok = ArrayList<TrashItem>()
        for ((f, t) in plan) if (f.renameTo(File(t.path))) { ok += t; gone += f.path; bytes += t.size } else failed++
        if (ok.size < plan.size) runCatching { write(old + ok) }
        return Done(gone, bytes, failed)
    }

    /** 되돌린 것의 (휴지통 항목 → 돌아간 경로). 그 자리에 다른 파일이 있으면 새 이름으로 */
    @Synchronized fun restore(items: List<TrashItem>): Map<TrashItem, String> {
        val back = LinkedHashMap<TrashItem, String>()
        for (t in items) {
            val want = File(t.orig); want.parentFile?.mkdirs()
            val dest = freeName(want)
            if (File(t.path).renameTo(dest)) back[t] = dest.absolutePath
        }
        val ids = back.keys.mapTo(HashSet()) { it.id }
        runCatching { write(read().filter { it.id !in ids }) }
        return back
    }

    @Synchronized fun purge(items: List<TrashItem>): Long {
        var b = 0L; val ids = HashSet<String>()
        for (t in items) { val f = File(t.path); if (f.parentFile == base && (f.delete() || !f.exists())) { b += t.size; ids += t.id } }
        runCatching { write(read().filter { it.id !in ids }) }
        return b
    }

    companion object {
        /** 파일이 하나도 없는 폴더만 지운다. 살펴본 뒤 파일이 생겼거나 볼 수 없는 폴더는 그대로 둔다 */
        fun removeEmpty(d: File): Boolean {
            val order = ArrayList<File>(); val stack = ArrayDeque<File>(); stack.add(d)
            while (stack.isNotEmpty()) {
                val x = stack.removeLast(); order += x
                for (f in x.listFiles() ?: return false) { if (!f.isDirectory) return false; stack.add(f) }
            }
            for (x in order.asReversed()) if (!x.delete()) return false   // delete() 는 빈 폴더만 지운다
            return true
        }

        /** 이미 있으면 '이름 (2).확장자' … 처럼 비어 있는 이름 */
        fun freeName(f: File): File {
            if (!f.exists()) return f
            val dot = f.name.lastIndexOf('.'); val stem = if (dot > 0) f.name.substring(0, dot) else f.name; val ext = if (dot > 0) f.name.substring(dot) else ""
            var i = 2
            while (true) { val x = File(f.parentFile, "$stem ($i)$ext"); if (!x.exists()) return x; i++ }
        }

        /** 파일 이름은 255바이트까지 — 앞에 번호를 붙여 넘치면 이름을 줄이고 확장자는 남긴다 */
        fun shortName(pre: String, name: String): String {
            val max = 250 - pre.length
            if (name.toByteArray().size <= max) return pre + name
            val dot = name.lastIndexOf('.'); val ext = if (dot > 0 && name.length - dot <= 12) name.substring(dot) else ""
            var stem = name.removeSuffix(ext)
            while (stem.isNotEmpty() && (stem + ext).toByteArray().size > max) stem = stem.dropLast(if (stem.last().isLowSurrogate()) 2 else 1)
            return pre + stem + ext
        }
    }
}

// ---------- 휴지통 (30일 뒤 자동 비움) ----------
object Trash {
    const val DIR = ".TaskNowTrash"
    private var box: TrashBox? = null
    private fun box(c: Context) = box ?: synchronized(this) { box ?: TrashBox(File(Scanner.ROOT, DIR), File(c.filesDir, "trash.json"),
        android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS), { Access.files() && Scanner.ROOT.canRead() }).also { box = it } }

    private fun rescan(c: Context, l: Collection<String>) { if (l.isNotEmpty()) MediaScannerConnection.scanFile(c, l.toTypedArray(), null, null) }

    fun list(c: Context): List<TrashItem> = box(c).list()
    fun remove(c: Context, files: List<File>): TrashBox.Done = box(c).remove(files, Prefs.useTrash).also { rescan(c, it.gone) }
    fun restore(c: Context, items: List<TrashItem>): Map<TrashItem, String> = box(c).restore(items).also { rescan(c, it.values) }
    fun purge(c: Context, items: List<TrashItem>): Long = box(c).purge(items)
    fun purgeOld(c: Context) { if (Access.files()) purge(c, list(c).filter { System.currentTimeMillis() - it.time > 30L * 86_400_000 }) }
}

// ---------- 중복: 마지막 한 벌은 절대 지우지 않음 ----------
object Copies {
    /** 고른 것 중 지워도 되는 것만: 남는 파일이 지금도 있고 내용이 한 바이트도 다르지 않을 때. 모두 골랐으면 keep 을 남긴다 */
    fun mayGo(group: List<File>, chosen: Set<String>, keep: File): List<File> {
        val go = group.filter { it.path in chosen && it.isFile }
        val stay = group.filter { it.path !in chosen && it.isFile }.ifEmpty { listOfNotNull(if (keep.isFile) keep else go.firstOrNull()) }
        return go.filter { g -> stay.any { it.path != g.path && same(it, g) } }
    }

    fun same(a: File, b: File): Boolean = try {
        a.length() == b.length() && a.inputStream().buffered(1 shl 17).use { x -> b.inputStream().buffered(1 shl 17).use { y ->
            val p = ByteArray(1 shl 16); val q = ByteArray(1 shl 16); var eq = true
            while (eq) { val n = full(x, p); val m = full(y, q); if (n != m) eq = false else if (n == 0) break else for (i in 0 until n) if (p[i] != q[i]) { eq = false; break } }
            eq
        } }
    } catch (_: Exception) { false }
    private fun full(s: java.io.InputStream, b: ByteArray): Int { var n = 0; while (n < b.size) { val k = s.read(b, n, b.size - n); if (k < 0) break; n += k }; return n }
}
