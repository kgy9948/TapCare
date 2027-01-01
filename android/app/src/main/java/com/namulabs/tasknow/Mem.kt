package com.namulabs.tasknow

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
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

    /** seen = 끝난 것을 직접 확인한 개수인지 (아니면 정리를 요청한 개수) */
    class CleanResult(val count: Int, val freed: Long, val before: Long, val after: Long, val seen: Boolean, val allowed: Boolean = true)

    /** Android 14 부터 앱은 자기 프로세스만 끝낼 수 있다 (killBackgroundProcesses 가 다른 앱에는 아무 일도 안 함) → Shizuku 셸의 am kill 로 */
    private fun viaShell(c: Context) = Build.VERSION.SDK_INT >= 34 && ShizukuGrant.state(c) == ShizukuGrant.State.READY
    fun canClean(c: Context) = Build.VERSION.SDK_INT < 34 || viaShell(c)
    fun cannot() = tr("이 Android 버전은 앱이 다른 앱을 끝내지 못하게 막아요. Shizuku 를 켜고 TapCare 를 허용하면 쓸 수 있어요. 앱 하나는 '앱 정보 › 강제 중지'로 끝낼 수 있어요.",
        "This Android version does not let an app end other apps. It works when Shizuku is running and TapCare is allowed in it. You can end a single app with App info › Force stop.")
    fun said(r: CleanResult) = when {
        !r.allowed -> cannot()
        r.seen -> tr("앱 ${r.count}개를 끝냈어요 · ${fmtBytes(r.freed)} 확보 (${fmtBytes(r.before)} → ${fmtBytes(r.after)})", "Ended ${r.count} apps · ${fmtBytes(r.freed)} freed (${fmtBytes(r.before)} → ${fmtBytes(r.after)})")
        else -> tr("앱 ${r.count}개에 정리를 요청했어요 · ${fmtBytes(r.freed)} 확보 (${fmtBytes(r.before)} → ${fmtBytes(r.after)})", "Asked Android to end ${r.count} apps · ${fmtBytes(r.freed)} freed (${fmtBytes(r.before)} → ${fmtBytes(r.after)})")
    }

    fun saidOne(label: String, r: CleanResult?) = when {
        r == null -> tr("$label: 끝내지 못했어요", "$label: could not be ended")
        !r.allowed -> cannot()
        r.count == 0 -> tr("$label: 지금 쓰이고 있거나 지켜야 하는 앱이라 그대로 두었어요", "$label: left alone, it is in use or must keep running")
        r.seen -> tr("$label: 끝냈어요 (${fmtBytes(r.freed)} 확보)", "$label: ended (${fmtBytes(r.freed)} freed)")
        else -> tr("$label: 정리를 요청했어요 (${fmtBytes(r.freed)} 확보)", "$label: asked Android to end it (${fmtBytes(r.freed)} freed)")
    }

    private val PKG_NAME = Regex("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*")
    /** 셸에 넘길 명령: 패키지 이름 모양이 아닌 것은 버린다 (다른 글이 명령으로 읽히지 않게) */
    fun killScript(pkgs: Collection<String>) = pkgs.filter { PKG_NAME.matches(it) }.joinToString("; ") { "am kill $it" }
    /** ps 의 이름들 → 지금 도는 패키지 */
    fun running(ps: String): Set<String> = ps.lines().mapTo(HashSet()) { it.trim().substringBefore(':') }

    /** 백그라운드(캐시) 프로세스 끝내기. 홈 · 키보드 · 접근성 · 알림 읽기 · 라이브 배경 화면은 건드리지 않음 */
    fun clean(c: Context, includeSystem: Boolean, only: Collection<String>? = null): CleanResult {
        val am = c.getSystemService(ActivityManager::class.java); val pm = c.packageManager
        val before = read(c).avail
        val all = only ?: pm.getInstalledApplications(0).filter { includeSystem || it.flags and ApplicationInfo.FLAG_SYSTEM == 0 }.map { it.packageName }
        val fl = Apps.flags(c, emptyList())
        val keep = HashSet<String>().apply {
            add(c.packageName); add("android"); add("com.android.systemui"); add("com.android.phone")
            add(ShizukuGrant.SHIZUKU_PKG)
            runCatching { c.getSystemService(android.telecom.TelecomManager::class.java).defaultDialerPackage }.getOrNull()?.let(::add)
            runCatching { android.provider.Telephony.Sms.getDefaultSmsPackage(c) }.getOrNull()?.let(::add)
            addAll(fl.home); fl.ime?.let(::add); addAll(fl.a11y); addAll(fl.listeners); fl.wallpaper?.let(::add)
        }
        if (!canClean(c)) return CleanResult(0, 0, before, before, seen = true, allowed = false)
        val go = all.filter { it !in keep }
        if (viaShell(c)) {
            val run = running(ShizukuGrant.exec("ps", "-A", "-o", "NAME").second); val live = go.filter { it in run }
            live.chunked(40).forEach { ShizukuGrant.exec("sh", "-c", killScript(it)) }
            Thread.sleep(1000)
            val left = running(ShizukuGrant.exec("ps", "-A", "-o", "NAME").second); val after = read(c).avail
            return CleanResult(live.count { it !in left }, (after - before).coerceAtLeast(0), before, after, seen = true)
        }
        var n = 0
        for (p in go) { try { am.killBackgroundProcesses(p); n++ } catch (_: Exception) {} }
        Thread.sleep(1200)
        val after = read(c).avail
        return CleanResult(n, (after - before).coerceAtLeast(0), before, after, seen = false)
    }
}
