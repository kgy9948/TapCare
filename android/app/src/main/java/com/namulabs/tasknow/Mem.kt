package com.namulabs.tasknow

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import java.io.File

class MemNow(val total: Long, val avail: Long, val threshold: Long, val low: Boolean, val info: Map<String, Long>) {
    val used get() = total - avail
    fun kb(k: String) = (info[k] ?: 0L) * 1024
}

object Mem {
    fun read(c: Context): MemNow {
        val am = c.getSystemService(ActivityManager::class.java); val mi = ActivityManager.MemoryInfo(); am.getMemoryInfo(mi)
        val m = HashMap<String, Long>()
        try { File("/proc/meminfo").forEachLine { l ->
            val k = l.substringBefore(':'); val v = l.substringAfter(':').trim().substringBefore(' ').toLongOrNull()
            if (v != null) m[k] = v } } catch (_: Exception) {}
        return MemNow(mi.totalMem, mi.availMem, mi.threshold, mi.lowMemory, m)
    }

    class CleanResult(val count: Int, val freed: Long, val before: Long, val after: Long)

    /** 백그라운드(캐시) 프로세스 끝내기. 홈 · 키보드 · 접근성 · 알림 읽기 · 라이브 배경 화면은 건드리지 않음 */
    fun clean(c: Context, includeSystem: Boolean, only: Collection<String>? = null): CleanResult {
        val am = c.getSystemService(ActivityManager::class.java); val pm = c.packageManager
        val before = read(c).avail
        val all = only ?: pm.getInstalledApplications(0).filter { includeSystem || it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }.map { it.packageName }
        val fl = Apps.flags(c, emptyList())
        val keep = HashSet<String>().apply {
            add(c.packageName); add("android"); add("com.android.systemui"); add("com.android.phone")
            addAll(fl.home); fl.ime?.let(::add); addAll(fl.a11y); addAll(fl.listeners); fl.wallpaper?.let(::add)
        }
        var n = 0
        for (p in all) if (p !in keep) { try { am.killBackgroundProcesses(p); n++ } catch (_: Exception) {} }
        Thread.sleep(1200)
        val after = read(c).avail
        return CleanResult(n, (after - before).coerceAtLeast(0), before, after)
    }
}
