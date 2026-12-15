package com.namulabs.tasknow

import android.app.UiModeManager
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.location.LocationManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.telephony.TelephonyManager
import android.view.Display

enum class Lv { OK, INFO, WARN, BAD }
class Check(val lv: Lv, val title: String, val detail: String, val intent: Intent? = null, val btn: String = "설정 열기")

/** 배터리를 많이 쓰게 만드는 설정 점검 (읽기만 하고, 바꾸는 건 사용자가 설정 화면에서) */
object Checkup {
    private fun sys(cr: ContentResolver, k: String) = try { Settings.System.getString(cr, k) } catch (_: Exception) { null }
    private fun glob(cr: ContentResolver, k: String) = try { Settings.Global.getString(cr, k) } catch (_: Exception) { null }
    private fun sec(cr: ContentResolver, k: String) = try { Settings.Secure.getString(cr, k) } catch (_: Exception) { null }
    private val samsung = Build.MANUFACTURER.equals("samsung", true)

    fun run(c: Context, drain: Drain?, bat: BatNow, fl: Flags?, userPkgs: Set<String>, sam: SamResult?, bs: BsResult?): List<Check> {
        val cr = c.contentResolver; val out = ArrayList<Check>()
        val disp = Intent(Settings.ACTION_DISPLAY_SETTINGS)

        // 실제 소모 기록
        drain?.offRate?.let { r ->
            val (v, lv) = DrainCalc.offVerdict(r)
            out += Check(arrayOf(Lv.OK, Lv.WARN, Lv.BAD)[lv], "화면 꺼진 동안 소모: 시간당 ${f1(r)}% ($v)",
                if (lv == 0) "대기 중 소모가 정상 범위예요 (보통 시간당 1% 미만)."
                else "화면이 꺼져 있는데도 배터리가 닳고 있어요. 아래 '의심 앱'에서 화면 꺼진 동안 실행된 앱 · 백그라운드 데이터를 확인하세요.")
        }
        drain?.onRate?.let { r ->
            val (v, lv) = DrainCalc.onVerdict(r)
            out += Check(arrayOf(Lv.OK, Lv.WARN, Lv.BAD)[lv], "화면 켜진 동안 소모: 시간당 ${f1(r)}% ($v)",
                if (lv == 0) "사용 중 소모는 보통 수준이에요." else "화면 밝기 · 주사율 · 게임/영상 · 약한 신호가 주된 원인이에요.", disp)
        }
        sam?.days?.filter { it.offMs > 3_600_000 }?.take(7)?.let { d ->
            if (d.isNotEmpty()) {
                val r = d.sumOf { it.offPct } / (d.sumOf { it.offMs } / 3_600_000.0)
                val (v, lv) = DrainCalc.offVerdict(r)
                out += Check(arrayOf(Lv.OK, Lv.WARN, Lv.BAD)[lv], "최근 ${d.size}일 화면 꺼짐 소모: 시간당 ${f1(r)}% ($v)", "삼성 기기 관리 기록 기준")
            }
        }
        if (bs != null && bs.onBatteryMs > 3_600_000 && bs.btScanMs > bs.onBatteryMs * 0.5)
            out += Check(Lv.WARN, "블루투스 검색이 거의 항상 켜져 있음", "배터리 사용 시간의 ${(bs.btScanMs * 100 / bs.onBatteryMs)}% 동안 주변 블루투스 기기를 찾고 있어요." +
                (if (samsung) " 설정 › 연결된 기기 › '근처 기기 검색'과 위치 › 위치 서비스 › '블루투스 검색'을 꺼 보세요." else " 위치 › 위치 서비스 › '블루투스 검색'을 꺼 보세요."),
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        bs?.uids?.firstOrNull { it.uid == -5 }?.let { if (it.mah > 50) out += Check(Lv.WARN, "핫스팟(테더링)이 ${it.mah.toInt()} mAh 사용", "핫스팟은 배터리를 아주 많이 써요. 다 쓰면 꺼 두세요.") }
        sam?.periods?.flatMap { it.apps }?.filter { it.uid == -5 && it.mah > 50 }?.maxByOrNull { it.mah }?.let {
            if (bs?.uids?.any { u -> u.uid == -5 && u.mah > 50 } != true)
                out += Check(Lv.WARN, "핫스팟(테더링)이 ${it.mah.toInt()} mAh 사용 (최근 기록)", "핫스팟은 배터리를 아주 많이 써요. 다 쓰면 꺼 두세요.") }

        // 배터리 자체
        if (bat.tempC >= 40) out += Check(Lv.BAD, "배터리 온도 ${f1(bat.tempC.toDouble())}°C", "뜨거우면 소모가 빨라지고 수명이 줄어요. 충전 중 게임 · 케이스 · 햇빛을 피하세요.")
        else if (bat.tempC >= 37) out += Check(Lv.WARN, "배터리 온도 ${f1(bat.tempC.toDouble())}°C", "조금 따뜻해요.")
        val health = sam?.health ?: if (bat.designMah != null && bat.estFullMah != null) bat.estFullMah * 100 / bat.designMah else null
        health?.let { h -> out += Check(when { h >= 90 -> Lv.OK; h >= 80 -> Lv.WARN; else -> Lv.BAD }, "배터리 수명 약 $h%",
            when { h >= 90 -> "아직 좋아요."; h >= 80 -> "새 배터리보다 사용 시간이 눈에 띄게 줄었어요."; else -> "교체를 생각할 때예요. 서비스 센터에서 점검받아 보세요." } +
                (bat.cycles?.let { " 충전 횟수 ${it}회." } ?: "")) }

        // 화면
        val auto = sys(cr, Settings.System.SCREEN_BRIGHTNESS_MODE) == "1"
        val br = sys(cr, Settings.System.SCREEN_BRIGHTNESS)?.toIntOrNull()
        if (!auto && br != null && br > 180) out += Check(Lv.WARN, "화면 밝기가 높고 자동 밝기가 꺼짐", "화면은 가장 큰 소모원이에요. 자동 밝기를 켜거나 낮춰 보세요.", disp)
        else if (!auto) out += Check(Lv.INFO, "자동 밝기 꺼짐", "밝기를 직접 낮게 쓰고 있다면 괜찮아요.", disp)
        else out += Check(Lv.OK, "자동 밝기 켜짐", "")
        val to = sys(cr, Settings.System.SCREEN_OFF_TIMEOUT)?.toLongOrNull()
        if (to != null) out += if (to > 120_000) Check(Lv.WARN, "화면 꺼짐 시간 ${fmtDur(to)}", "30초 ~ 1분으로 줄이면 아껴요.", disp)
                               else Check(Lv.OK, "화면 꺼짐 시간 ${fmtDur(to)}", "")
        val hz = try { c.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).refreshRate } catch (_: Exception) { 60f }
        val sRate = if (samsung) sys(cr, "refresh_rate_mode") ?: sec(cr, "refresh_rate_mode") else null
        if (hz > 61 || sRate == "1" || sRate == "2") out += Check(Lv.INFO, "높은 주사율 (${hz.toInt()}Hz)", "부드럽지만 더 써요. 배터리가 급하면 '표준(60Hz)'으로.", disp)
        else out += Check(Lv.OK, "주사율 60Hz (표준)", "")
        val night = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val um = c.getSystemService(UiModeManager::class.java)
        if (!night && um.nightMode != UiModeManager.MODE_NIGHT_AUTO) out += Check(Lv.INFO, "다크 모드 꺼짐", "OLED 화면에서는 다크 모드가 화면 소모를 줄여요.", disp)
        val aod = sec(cr, "doze_always_on") ?: if (samsung) sys(cr, "aod_mode") else null
        if (aod == "1") {
            val tap = samsung && sys(cr, "aod_tap_to_show_mode") == "1"
            out += if (tap) Check(Lv.OK, "AOD: 탭해서 표시", "필요할 때만 켜져서 괜찮아요.") else Check(Lv.INFO, "AOD(항상 켜진 화면) 켜짐", "하루 몇 % 를 써요. '탭해서 표시'나 '예약'으로 줄일 수 있어요.", Intent(Settings.ACTION_SETTINGS))
        }
        try { if (c.getSystemService(android.app.WallpaperManager::class.java).wallpaperInfo != null)
            out += Check(Lv.INFO, "움직이는 배경 화면 사용 중", "정지 배경 화면이 덜 써요.", Intent(Intent.ACTION_SET_WALLPAPER)) } catch (_: Exception) {}

        // 연결 · 검색
        val loc = try { c.getSystemService(LocationManager::class.java).isLocationEnabled } catch (_: Exception) { false }
        val locI = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        if (glob(cr, "ble_scan_always_enabled") == "1") out += Check(Lv.WARN, "블루투스 검색 항상 켜짐", "블루투스를 꺼도 위치 정확도를 위해 계속 검색해요. 위치 › 위치 서비스에서 끌 수 있어요.", locI)
        if (glob(cr, "wifi_scan_always_enabled") == "1") out += Check(Lv.INFO, "Wi-Fi 검색 항상 켜짐", "Wi-Fi 를 꺼도 계속 검색해요. 위치 › 위치 서비스에서 끌 수 있어요.", locI)
        if (samsung && (sys(cr, "nearby_scanning_enabled") == "1" || glob(cr, "nearby_scanning_enabled") == "1"))
            out += Check(Lv.WARN, "근처 기기 검색 켜짐 (삼성)", "주변 갤럭시 기기를 계속 찾아요. 설정 › 연결된 기기에서 끌 수 있어요.", Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        if (loc) out += Check(Lv.INFO, "위치 켜짐", "위치를 '항상' 쓰는 앱 ${fl?.bgLocation?.count { it in userPkgs } ?: 0}개. 필요 없는 앱은 '사용 중에만'으로.", locI)
        if (!android.content.ContentResolver.getMasterSyncAutomatically()) out += Check(Lv.OK, "자동 동기화 꺼짐", "")
        try {
            val tm = c.getSystemService(TelephonyManager::class.java)
            if (Build.VERSION.SDK_INT >= 28) tm.signalStrength?.level?.let { lv ->
                if (lv <= 1) out += Check(Lv.WARN, "휴대폰 신호 약함", "신호가 약하면 모뎀이 세게 일해서 배터리가 빨리 닳아요. 실내에서는 Wi-Fi 통화 · Wi-Fi 를 쓰세요.") }
        } catch (_: Exception) {}
        if (glob(cr, "stay_on_while_plugged_in")?.let { it != "0" } == true) out += Check(Lv.INFO, "충전 중 화면 켜짐 유지 (개발자 옵션)", "", Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))

        // 절전
        val pw = c.getSystemService(PowerManager::class.java)
        out += if (pw.isPowerSaveMode) Check(Lv.OK, "절전 모드 켜짐", "") else Check(Lv.INFO, "절전 모드 꺼짐", "급할 때 켜면 백그라운드 · 밝기 · 성능을 줄여요.", Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        glob(cr, "adaptive_battery_management_enabled")?.let { if (it == "0") out += Check(Lv.WARN, "적응형 배터리 꺼짐", "잘 안 쓰는 앱을 자동으로 제한해 줘요.", Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }

        // 백그라운드에서 오래 살 수 있는 앱
        fl?.let { f ->
            val unr = f.unrestricted.count { it in userPkgs && it != PKG }
            if (unr > 0) out += Check(if (unr > 8) Lv.WARN else Lv.INFO, "배터리 '제한 없음' 앱 ${unr}개", "이 앱들은 절전 제한을 받지 않아요. 앱 탭의 '권한' 에서 확인하세요.",
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            val a = f.a11y.count { it != PKG }; if (a > 0) out += Check(Lv.INFO, "접근성 서비스 ${a}개 켜짐", "항상 실행돼요. 안 쓰는 건 끄세요.", Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        return out.sortedBy { when (it.lv) { Lv.BAD -> 0; Lv.WARN -> 1; Lv.INFO -> 2; Lv.OK -> 3 } }
    }
}
