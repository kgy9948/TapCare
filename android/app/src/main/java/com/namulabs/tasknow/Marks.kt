package com.namulabs.tasknow

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream

/** '바꾸기 전후'의 기준 시각들: 앱 설치 · 업데이트, Android 업데이트, 내가 적은 표시 */
object Marks {
    private fun sp(c: Context) = c.getSharedPreferences("tasknow", Context.MODE_PRIVATE)
    private fun own(c: Context) = Changes.parse(sp(c).getString("marks", "") ?: "")

    @Synchronized fun add(c: Context, name: String, t: Long = System.currentTimeMillis(), kind: Int = 3) {
        val n = Changes.clean(name); if (n.isEmpty()) return
        sp(c).edit().putString("marks", Changes.format(own(c) + Mark(t, n, null, kind))).apply()
    }
    @Synchronized fun remove(c: Context, m: Mark) = sp(c).edit().putString("marks", Changes.format(own(c).filter { it.t != m.t || it.name != m.name })).apply()

    /** 켤 때: Android 빌드가 바뀌었으면 표시 하나 (첫 실행은 기억만) */
    fun noteSystem(c: Context) {
        val now = Build.FINGERPRINT ?: return; val was = sp(c).getString("osBuild", null)
        if (was == now) return
        if (was != null) add(c, "Android ${Build.VERSION.RELEASE} (${Build.DISPLAY})", kind = 2)
        sp(c).edit().putString("osBuild", now).apply()
    }

    /** 기록이 남아 있는 13일 안의 표시, 최신이 앞. 시스템 앱은 업데이트만 */
    fun all(c: Context): List<Mark> {
        val pm = c.packageManager; val from = System.currentTimeMillis() - 13L * 86_400_000
        val apps = pm.getInstalledPackages(0).mapNotNull { p ->
            if (p.packageName == PKG || p.lastUpdateTime < from) return@mapNotNull null
            val ai = p.applicationInfo ?: return@mapNotNull null
            if (ai.flags and ApplicationInfo.FLAG_SYSTEM != 0 && ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP == 0) return@mapNotNull null
            Mark(p.lastUpdateTime, ai.loadLabel(pm).toString(), p.packageName, if (p.firstInstallTime == p.lastUpdateTime) 1 else 0)
        }
        return (apps + own(c).filter { it.t >= from }).sortedByDescending { it.t }
    }
    fun kind(m: Mark) = when (m.kind) { 0 -> tr("앱 업데이트", "App updated"); 1 -> tr("앱 설치", "App installed"); 2 -> tr("Android 업데이트", "Android updated"); else -> tr("내 표시", "My mark") }
}

/** 다운로드 폴더에 저장. 다 쓰지 못하면 반쪽 파일을 남기지 않고 예외 */
object Downloads {
    /** 저장한 곳을 사람이 읽는 글로 */
    fun save(c: Context, folder: String, name: String, mime: String, write: (OutputStream) -> Unit): String {
        if (Build.VERSION.SDK_INT >= 29) {
            val cr = c.contentResolver
            val v = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name); put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/" + folder); put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v) ?: throw java.io.IOException("MediaStore")
            try {
                (cr.openOutputStream(uri) ?: throw java.io.IOException("MediaStore")).use(write)
                cr.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            } catch (e: Throwable) { runCatching { cr.delete(uri, null, null) }; throw e }
        } else {
            val d = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), folder).apply { mkdirs() }
            val f = TrashBox.freeName(File(d, name)); val tmp = File(d, f.name + ".part")
            try { tmp.outputStream().use(write); if (!tmp.renameTo(f)) throw java.io.IOException(f.name) } finally { tmp.delete() }
        }
        return "$folder/$name"
    }
}

/** 지우기 전에 어떤 파일인지 다른 앱으로 열어 보기: 그 파일 하나만, 읽기만 허용 */
object Peek {
    fun open(c: Context, f: File) {
        if (!f.isFile) { c.toast(tr("파일이 없어요", "The file is gone")); return }
        val ext = f.name.substringAfterLast('.', "").lowercase()
        if (kindOf(ext) == Kind.APK) { c.toast(tr("설치 파일은 여기서 열지 않아요", "Installers are not opened from here")); return }
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: if (ext == "log") "text/plain" else "*/*"
        try {
            val u = FileProvider.getUriForFile(c, "$PKG.files", f)
            c.startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW).setDataAndType(u, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), f.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (_: Exception) { c.toast(tr("이 파일을 열 앱이 없어요", "No app can open this file")) }
    }
}
