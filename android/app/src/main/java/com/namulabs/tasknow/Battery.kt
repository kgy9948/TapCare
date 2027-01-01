package com.namulabs.tasknow

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import java.io.File
import kotlin.math.abs

data class BatNow(
    val pct: Float, val charging: Boolean, val plugged: Int, val status: Int, val health: Int, val tempC: Float, val voltMv: Int,
    val tech: String, val currentMa: Int?, val counterMah: Int?, val cycles: Int?, val chargeLeftMs: Long?,
    val designMah: Int?, val estFullMah: Int?,
) {
    val healthText get() = when (health) {
        BatteryManager.BATTERY_HEALTH_GOOD -> tr("좋음", "Good"); BatteryManager.BATTERY_HEALTH_OVERHEAT -> tr("과열", "Too hot")
        BatteryManager.BATTERY_HEALTH_DEAD -> tr("수명 다함", "Worn out"); BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> tr("과전압", "Over-voltage")
        BatteryManager.BATTERY_HEALTH_COLD -> tr("너무 차가움", "Too cold"); BatteryManager.BATTERY_HEALTH_UNSPECIFIED_FAILURE -> tr("이상", "Fault")
        else -> tr("알 수 없음", "Unknown")
    }
    val plugText get() = when (plugged) {
        BatteryManager.BATTERY_PLUGGED_AC -> tr("충전기", "Charger"); BatteryManager.BATTERY_PLUGGED_USB -> "USB"
        BatteryManager.BATTERY_PLUGGED_WIRELESS -> tr("무선", "Wireless"); else -> tr("배터리 사용 중", "On battery")
    }
    val statusText get() = when (status) {
        BatteryManager.BATTERY_STATUS_CHARGING -> tr("충전 중", "Charging"); BatteryManager.BATTERY_STATUS_FULL -> tr("완충", "Full")
        BatteryManager.BATTERY_STATUS_NOT_CHARGING -> tr("연결됨 · 충전 안 함", "Plugged in · not charging"); else -> tr("방전 중", "Discharging")
    }
}

object Bat {
    /** µA 또는 mA 로 오는 값을 mA 로 (폰마다 다름: 삼성은 mA, 대부분 µA) */
    private fun toMa(v: Int) = if (abs(v) < 10000) v else v / 1000

    fun read(c: Context): BatNow {
        val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100)?.takeIf { it > 0 } ?: 100
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, 0) ?: 0
        val plugged = i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val bm = c.getSystemService(BatteryManager::class.java)
        val cur = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW).takeIf { it != Int.MIN_VALUE && it != 0 }?.let(::toMa)
        val ccRaw = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER).takeIf { it > 0 && it != Int.MIN_VALUE }
        val counter = ccRaw?.let { if (it > 100_000) it / 1000 else it }   // µAh → mAh
        val pct = if (level >= 0) level * 100f / scale else 0f
        val cycles = if (Build.VERSION.SDK_INT >= 34) i?.getIntExtra(BatteryManager.EXTRA_CYCLE_COUNT, -1)?.takeIf { it > 0 } else null
        val left = if (Build.VERSION.SDK_INT >= 28) bm.computeChargeTimeRemaining().takeIf { it > 0 } else null
        val design = designCapacity(c)
        val estFull = if (counter != null && pct >= 15) (counter / (pct / 100f)).toInt() else null
        return BatNow(pct, status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL || plugged != 0,
            plugged, status, i?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0) ?: 0,
            (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0) / 10f, i?.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0) ?: 0,
            i?.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) ?: "", cur, counter, cycles, left, design, estFull)
    }

    private var design: Int? = null; private var designTried = false
    /** 설계 용량: 숨은 PowerProfile (실패하면 null) */
    fun designCapacity(c: Context): Int? {
        if (designTried) return design
        designTried = true
        design = try {
            val cls = Class.forName("com.android.internal.os.PowerProfile")
            val pp = cls.getConstructor(Context::class.java).newInstance(c)
            (cls.getMethod("getBatteryCapacity").invoke(pp) as Double).toInt().takeIf { it > 500 }
        } catch (_: Throwable) { null }
        return design
    }
}

// ---------- 배터리 기록 (15분마다 · 화면/충전 변화 때) ----------
data class Sample(val t: Long, val pct: Float, val chg: Boolean, val screen: Boolean, val tempC: Float, val ma: Int?, val mah: Int?)

object Samples {
    private const val KEEP_MS = 14L * 86_400_000
    private fun file(c: Context) = File(c.filesDir, "samples.csv")

    @Synchronized fun record(c: Context) {
        val b = Bat.read(c); val on = c.getSystemService(PowerManager::class.java).isInteractive
        val f = file(c); val now = System.currentTimeMillis()
        val line = "$now,${b.pct},${if (b.charging) 1 else 0},${if (on) 1 else 0},${b.tempC},${b.currentMa ?: ""},${b.counterMah ?: ""}\n"
        f.appendText(line)
        if (f.length() > 300_000) {   // 오래된 기록 정리
            val keep = f.readLines().filter { it.substringBefore(',').toLongOrNull()?.let { t -> now - t < KEEP_MS } == true }
            writeSafely(f, keep.joinToString("\n", postfix = "\n"))
        }
    }

    @Synchronized fun load(c: Context): List<Sample> {
        val f = file(c); if (!f.exists()) return emptyList()
        return f.readLines().mapNotNull { l ->
            val p = l.split(','); if (p.size < 5) return@mapNotNull null
            try { Sample(p[0].toLong(), p[1].toFloat(), p[2] == "1", p[3] == "1", p[4].toFloat(), p.getOrNull(5)?.toIntOrNull(), p.getOrNull(6)?.toIntOrNull()) }
            catch (_: Exception) { null }
        }.sortedBy { it.t }
    }
    @Synchronized fun clear(c: Context) { file(c).delete() }
}

class SampleJob : JobService() {
    override fun onStartJob(p: JobParameters?): Boolean { App.bg.execute { try { Samples.record(this); Widget.update(this) } catch (e: Throwable) { android.util.Log.e("TapCare", "sample job failed", e); Hub.lastError = "sample job: $e".take(300) } finally { jobFinished(p, false) } }; return true }
    override fun onStopJob(p: JobParameters?) = false
    companion object {
        fun schedule(c: Context) {
            val js = c.getSystemService(JobScheduler::class.java)
            if (Prefs.sampleMin <= 0) { js.cancel(1); return }
            val period = Prefs.sampleMin * 60_000L
            val cur = js.getPendingJob(1)
            if (cur != null && cur.intervalMillis == period) return
            js.schedule(JobInfo.Builder(1, ComponentName(c, SampleJob::class.java)).setPeriodic(period).setPersisted(true).build())
        }
    }
}

// ---------- 소모 속도 분석 ----------
/** offRate · onRate 는 %/시간. null = 아직 자료 부족 */
data class Drain(val offRate: Double?, val onRate: Double?, val offH: Double, val onH: Double, val allRate: Double?, val spans: Int)

object DrainCalc {
    fun overlap(a: Long, b: Long, iv: List<LongArray>): Long {
        var s = 0L
        for (x in iv) { val lo = maxOf(a, x[0]); val hi = minOf(b, x[1]); if (hi > lo) s += hi - lo }
        return s
    }

    fun analyze(samples: List<Sample>, screenOn: List<LongArray>?, from: Long): Drain {
        var offDrop = 0.0; var offMs = 0L; var onDrop = 0.0; var onMs = 0L; var allDrop = 0.0; var allMs = 0L; var n = 0
        val s = samples.filter { it.t >= from }
        for (i in 1 until s.size) {
            val a = s[i - 1]; val b = s[i]; val dt = b.t - a.t
            if (a.chg || b.chg || dt <= 0 || dt > 12 * 3_600_000L) continue
            val drop = (a.pct - b.pct).toDouble(); if (drop < 0) continue
            val onFrac = if (screenOn != null) overlap(a.t, b.t, screenOn).toDouble() / dt else ((if (a.screen) 1 else 0) + (if (b.screen) 1 else 0)) / 2.0
            allDrop += drop; allMs += dt; n++
            when {
                onFrac < 0.08 -> { offDrop += drop; offMs += dt }
                onFrac > 0.75 -> { onDrop += drop; onMs += dt }
            }
        }
        val h = 3_600_000.0
        return Drain(if (offMs > 1.5 * h) offDrop / (offMs / h) else null, if (onMs > 0.4 * h) onDrop / (onMs / h) else null,
            offMs / h, onMs / h, if (allMs > h) allDrop / (allMs / h) else null, n)
    }

    fun offVerdict(r: Double) = when { r < 0.8 -> tr("정상", "normal") to 0; r < 1.6 -> tr("약간 높음", "a bit high") to 1; else -> tr("높음", "high") to 2 }
    fun onVerdict(r: Double) = when { r < 12 -> tr("정상", "normal") to 0; r < 20 -> tr("약간 높음", "a bit high") to 1; else -> tr("높음", "high") to 2 }
}
