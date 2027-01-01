package com.namulabs.tasknow

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.widget.RemoteViews
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// =================== 충전 기록 (잔량 기록에서 충전 구간을 뽑음) ===================
class ChargeSession(val start: Long, val end: Long, val from: Float, val to: Float, val maxTemp: Float, val capMah: Int?, val fullMs: Long, val ongoing: Boolean) {
    val gain get() = to - from
    val ms get() = end - start
    /** %/시간 */
    val speed get() = if (ms > 60_000) gain / (ms / 3_600_000.0) else 0.0
}

object Charges {
    /** 최신 것이 앞. 꽂은 기록부터 뽑은 기록(30분 안)까지 한 번으로 셈 */
    fun sessions(s: List<Sample>): List<ChargeSession> {
        val out = ArrayList<ChargeSession>()
        var i = 0
        while (i < s.size) {
            if (!s[i].chg) { i++; continue }
            var j = i
            while (j + 1 < s.size && s[j + 1].chg && s[j + 1].t - s[j].t < 3 * 3_600_000L) j++
            val endIdx = if (j + 1 < s.size && !s[j + 1].chg && s[j + 1].t - s[j].t < 30 * 60_000L) j + 1 else j
            val a = s[i]; val b = s[endIdx]
            var full = 0L; var mt = a.tempC
            for (k in i until endIdx) { if (s[k].pct >= 99f) full += s[k + 1].t - s[k].t; mt = maxOf(mt, s[k + 1].tempC) }
            val gain = b.pct - a.pct
            val cap = if (a.mah != null && b.mah != null && gain >= 15f) ((b.mah - a.mah) / gain * 100).toInt().takeIf { it in 500..30000 } else null
            val ongoing = j == s.lastIndex
            if (gain >= 1f || ongoing) out += ChargeSession(a.t, b.t, a.pct, b.pct, mt, cap, full, ongoing)
            i = j + 1
        }
        return out.reversed()
    }
}

// =================== 일별 요약 ===================
class DayStat(val day: Long, val screenMs: Long?, val used: Double, val charged: Double)

object Daily {
    fun compute(s: List<Sample>, scr: List<LongArray>?, now: Long, days: Int = 7): List<DayStat> {
        val cal = Calendar.getInstance().apply {
            timeInMillis = now; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        val out = ArrayList<DayStat>()
        var end = now
        repeat(days) {
            val a = cal.timeInMillis
            var used = 0.0; var charged = 0.0; var any = false
            for (k in 1 until s.size) {
                val x = s[k - 1]; val y = s[k]
                if (y.t < a || y.t >= end || y.t - x.t > 12 * 3_600_000L) continue
                any = true
                val d = (y.pct - x.pct).toDouble()
                if (d < 0 && !x.chg) used -= d else if (d > 0) charged += d
            }
            val sm = scr?.let { DrainCalc.overlap(a, end, it) }
            if (any || (sm ?: 0L) > 0) out += DayStat(a, sm, used, charged)
            end = a; cal.add(Calendar.DAY_OF_MONTH, -1)
        }
        return out
    }
    fun dayName(t: Long): String = SimpleDateFormat("M/d (E)", Locale.getDefault()).format(Date(t))
}

// =================== 진단 보고서 (글로 공유) ===================
object Report {
    fun build(c: Context): String {
        val sb = StringBuilder()
        fun line(s: String) { sb.append(s).append('\n') }
        val ver = runCatching { c.packageManager.getPackageInfo(c.packageName, 0).versionName }.getOrNull() ?: ""
        line(c.getString(R.string.r_title, ver, SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())))
        line(c.getString(R.string.r_device, "${Build.MANUFACTURER} ${Build.MODEL}", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"))
        line("")
        val b = Hub.bat ?: Bat.read(c)
        line(c.getString(R.string.r_battery, f1(b.pct.toDouble()), if (b.charging) c.getString(R.string.live_charging) else c.getString(R.string.live_discharging),
            f1(b.tempC.toDouble()), b.voltMv, b.healthText))
        b.estFullMah?.let { line(c.getString(R.string.r_capacity, it, b.designMah?.let { d -> "$d mAh" } ?: "-")) }
        (b.cycles ?: Hub.sam?.cycles)?.let { line(c.getString(R.string.r_cycles, it)) }
        Hub.sam?.health?.let { line(c.getString(R.string.r_health_samsung, it)) }
        Hub.drain?.offRate?.let { line(c.getString(R.string.r_drain_off, f1(it))) }
        Hub.drain?.onRate?.let { line(c.getString(R.string.r_drain_on, f1(it))) }
        val ch = Hub.charges.filter { !it.ongoing }
        if (ch.isNotEmpty()) {
            val caps = ch.mapNotNull { it.capMah }
            line(c.getString(R.string.r_charges, ch.size, if (caps.isEmpty()) "-" else "${caps.average().toInt()} mAh"))
        }
        val measured = Hub.measured()
        if (measured.isNotEmpty()) {
            line(""); line(c.getString(R.string.r_apps_measured, Hub.measuredTitle))
            measured.take(8).forEach { line("  • ${it.name} — ${f1(it.mah)} mAh") }
        } else if (Hub.suspects.isNotEmpty()) {
            line(""); line(c.getString(R.string.r_apps_suspect))
            Hub.suspects.take(8).forEach { line("  • ${it.label} — ${it.reasons.take(2).joinToString(" · ")}") }
        }
        val bad = Hub.checks?.filter { it.lv == Lv.WARN || it.lv == Lv.BAD }.orEmpty()
        line(""); line(c.getString(R.string.r_checks))
        if (bad.isEmpty()) line("  " + c.getString(R.string.r_none)) else bad.forEach { line("  • ${it.title}") }
        line("")
        val m = Mem.read(c)
        line(c.getString(R.string.r_memory, fmtBytes(m.used), fmtBytes(m.total)))
        runCatching { val st = StatFs(Environment.getDataDirectory().path); line(c.getString(R.string.r_storage, fmtBytes(st.totalBytes - st.availableBytes), fmtBytes(st.totalBytes))) }
        line(""); line(c.getString(R.string.r_footer))
        return sb.toString()
    }

    fun share(c: Context) {
        val t = try { build(c) } catch (e: Exception) { c.toast("${e.message}"); return }
        val i = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, t).putExtra(Intent.EXTRA_SUBJECT, c.getString(R.string.report_subject))
        c.go(Intent.createChooser(i, c.getString(R.string.report_btn)))
    }
}

// =================== 홈 화면 위젯 ===================
class NowWidget : AppWidgetProvider() {
    override fun onUpdate(c: Context, m: AppWidgetManager, ids: IntArray) { Widget.update(c) }
}

object Widget {
    fun has(c: Context): Boolean = try {
        AppWidgetManager.getInstance(c).getAppWidgetIds(ComponentName(c, NowWidget::class.java)).isNotEmpty()
    } catch (_: Exception) { false }

    /** 위젯이 있을 때만 그림 (15분 기록 · 화면 켜짐 · 앱 열 때 · 시스템 갱신 30분) */
    fun update(app: Context) {
        try {
            val c = Lang.wrap(app)   // 위젯 글도 앱에서 고른 언어로
            val m = AppWidgetManager.getInstance(c) ?: return
            val ids = m.getAppWidgetIds(ComponentName(c, NowWidget::class.java)); if (ids.isEmpty()) return
            val b = Bat.read(c); val mem = Mem.read(c)
            val st = StatFs(Environment.getDataDirectory().path)
            val now = System.currentTimeMillis()
            val off = DrainCalc.analyze(Samples.load(c), null, now - 7 * 86_400_000L).offRate
            val v = RemoteViews(c.packageName, R.layout.widget_now)
            v.setTextViewText(R.id.w_pct, "${b.pct.toInt()}%")
            v.setProgressBar(R.id.w_bar, 100, b.pct.toInt(), false)
            v.setTextViewText(R.id.w_state, when {
                b.charging -> c.getString(R.string.w_charging)
                off != null -> c.getString(R.string.w_off_rate, f1(off))
                else -> c.getString(R.string.w_on_battery)
            } + " · ${f1(b.tempC.toDouble())}°C")
            v.setTextViewText(R.id.w_ram, c.getString(R.string.w_ram, (mem.used * 100 / mem.total.coerceAtLeast(1)).toInt()))
            v.setTextViewText(R.id.w_store, c.getString(R.string.w_free, fmtBytes(st.availableBytes)))
            v.setTextViewText(R.id.w_time, SimpleDateFormat("HH:mm", Locale.US).format(Date(now)))
            val pi = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            v.setOnClickPendingIntent(R.id.w_root, pi)
            m.updateAppWidget(ids, v)
        } catch (e: Throwable) { android.util.Log.e("TapCare", "widget update failed", e) }
    }

    /** 런처가 지원하면 '홈 화면에 추가' 창을 띄움 */
    fun requestPin(c: Context): Boolean = try {
        val m = AppWidgetManager.getInstance(c)
        m.isRequestPinAppWidgetSupported && m.requestPinAppWidget(ComponentName(c, NowWidget::class.java), null, null)
    } catch (_: Exception) { false }
}
