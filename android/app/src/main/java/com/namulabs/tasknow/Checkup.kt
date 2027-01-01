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
class Check(val lv: Lv, val title: String, val detail: String, val intent: Intent? = null, val btn: String = tr("설정 열기", "Open settings"))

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
            out += Check(arrayOf(Lv.OK, Lv.WARN, Lv.BAD)[lv], tr("화면 꺼진 동안 소모: 시간당 ${f1(r)}% ($v)", "Screen-off drain: ${f1(r)}% per hour (${v})"),
                if (lv == 0) tr("대기 중 소모가 정상 범위예요 (보통 시간당 1% 미만).", "Idle drain is in the normal range (usually under 1% per hour).")
                else tr("화면이 꺼져 있는데도 배터리가 닳고 있어요. 아래 '의심 앱'에서 화면 꺼진 동안 실행된 앱 · 백그라운드 데이터를 확인하세요.", "The battery drains although the screen is off. Look at the suspected apps below: what ran with the screen off and used background data."))
        }
        drain?.onRate?.let { r ->
            val (v, lv) = DrainCalc.onVerdict(r)
            out += Check(arrayOf(Lv.OK, Lv.WARN, Lv.BAD)[lv], tr("화면 켜진 동안 소모: 시간당 ${f1(r)}% ($v)", "Screen-on drain: ${f1(r)}% per hour (${v})"),
                if (lv == 0) tr("사용 중 소모는 보통 수준이에요.", "Drain while in use is about average.") else tr("화면 밝기 · 주사율 · 게임/영상 · 약한 신호가 주된 원인이에요.", "Brightness, refresh rate, games or video and a weak signal are the main causes."), disp)
        }
        sam?.days?.filter { it.offMs > 3_600_000 }?.take(7)?.let { d ->
            if (d.isNotEmpty()) {
                val r = d.sumOf { it.offPct } / (d.sumOf { it.offMs } / 3_600_000.0)
                val (v, lv) = DrainCalc.offVerdict(r)
                out += Check(arrayOf(Lv.OK, Lv.WARN, Lv.BAD)[lv], tr("최근 ${d.size}일 화면 꺼짐 소모: 시간당 ${f1(r)}% ($v)", "Screen-off drain over the last ${d.size} days: ${f1(r)}% per hour (${v})"), tr("삼성 기기 관리 기록 기준", "From the Samsung Device Care records"))
            }
        }
        if (bs != null && bs.onBatteryMs > 3_600_000 && bs.btScanMs > bs.onBatteryMs * 0.5)
            out += Check(Lv.WARN, tr("블루투스 검색이 거의 항상 켜져 있음", "Bluetooth scanning is on almost all the time"), tr("배터리 사용 시간의 ${(bs.btScanMs * 100 / bs.onBatteryMs)}% 동안 주변 블루투스 기기를 찾고 있어요.", "The phone was looking for Bluetooth devices ${(bs.btScanMs * 100 / bs.onBatteryMs)}% of the time on battery.") +
                (if (samsung) tr(" 설정 › 연결된 기기 › '근처 기기 검색'과 위치 › 위치 서비스 › '블루투스 검색'을 꺼 보세요.", " Try turning off Settings › Connected devices › Nearby device scanning and Location › Location services › Bluetooth scanning.") else tr(" 위치 › 위치 서비스 › '블루투스 검색'을 꺼 보세요.", " Try turning off Location › Location services › Bluetooth scanning.")),
                Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        bs?.uids?.firstOrNull { it.uid == -5 }?.let { if (it.mah > 50) out += Check(Lv.WARN, tr("핫스팟(테더링)이 ${it.mah.toInt()} mAh 사용", "Hotspot (tethering) used ${it.mah.toInt()} mAh"), tr("핫스팟은 배터리를 아주 많이 써요. 다 쓰면 꺼 두세요.", "A hotspot uses a lot of battery. Turn it off when you are done.")) }
        sam?.periods?.flatMap { it.apps }?.filter { it.uid == -5 && it.mah > 50 }?.maxByOrNull { it.mah }?.let {
            if (bs?.uids?.any { u -> u.uid == -5 && u.mah > 50 } != true)
                out += Check(Lv.WARN, tr("핫스팟(테더링)이 ${it.mah.toInt()} mAh 사용 (최근 기록)", "Hotspot (tethering) used ${it.mah.toInt()} mAh (recent records)"), tr("핫스팟은 배터리를 아주 많이 써요. 다 쓰면 꺼 두세요.", "A hotspot uses a lot of battery. Turn it off when you are done.")) }

        // 배터리 자체
        if (bat.tempC >= 40) out += Check(Lv.BAD, tr("배터리 온도 ${f1(bat.tempC.toDouble())}°C", "Battery temperature ${f1(bat.tempC.toDouble())}°C"), tr("뜨거우면 소모가 빨라지고 수명이 줄어요. 충전 중 게임 · 케이스 · 햇빛을 피하세요.", "Heat drains the battery faster and shortens its life. Avoid gaming while charging, thick cases and sunlight."))
        else if (bat.tempC >= 37) out += Check(Lv.WARN, tr("배터리 온도 ${f1(bat.tempC.toDouble())}°C", "Battery temperature ${f1(bat.tempC.toDouble())}°C"), tr("조금 따뜻해요.", "A little warm."))
        val health = sam?.health ?: if (bat.designMah != null && bat.estFullMah != null) bat.estFullMah * 100 / bat.designMah else null
        health?.let { h -> out += Check(when { h >= 90 -> Lv.OK; h >= 80 -> Lv.WARN; else -> Lv.BAD }, tr("배터리 수명 약 $h%", "Battery health about ${h}%"),
            when { h >= 90 -> tr("아직 좋아요.", "Still good."); h >= 80 -> tr("새 배터리보다 사용 시간이 눈에 띄게 줄었어요.", "It lasts noticeably shorter than a new battery."); else -> tr("교체를 생각할 때예요. 서비스 센터에서 점검받아 보세요.", "Time to think about a replacement. Have it checked at a service centre.") } +
                (bat.cycles?.let { tr(" 충전 횟수 ${it}회.", " ${it} charge cycles.") } ?: "")) }

        // 화면
        val auto = sys(cr, Settings.System.SCREEN_BRIGHTNESS_MODE) == "1"
        val br = sys(cr, Settings.System.SCREEN_BRIGHTNESS)?.toIntOrNull()
        if (!auto && br != null && br > 180) out += Check(Lv.WARN, tr("화면 밝기가 높고 자동 밝기가 꺼짐", "Brightness is high and adaptive brightness is off"), tr("화면은 가장 큰 소모원이에요. 자동 밝기를 켜거나 낮춰 보세요.", "The screen uses the most battery. Turn on adaptive brightness or lower it."), disp)
        else if (!auto) out += Check(Lv.INFO, tr("자동 밝기 꺼짐", "Adaptive brightness is off"), tr("밝기를 직접 낮게 쓰고 있다면 괜찮아요.", "Fine if you keep the brightness low yourself."), disp)
        else out += Check(Lv.OK, tr("자동 밝기 켜짐", "Adaptive brightness is on"), "")
        val to = sys(cr, Settings.System.SCREEN_OFF_TIMEOUT)?.toLongOrNull()
        if (to != null) out += if (to > 120_000) Check(Lv.WARN, tr("화면 꺼짐 시간 ${fmtDur(to)}", "Screen timeout ${fmtDur(to)}"), tr("30초 ~ 1분으로 줄이면 아껴요.", "30 seconds to 1 minute saves battery."), disp)
                               else Check(Lv.OK, tr("화면 꺼짐 시간 ${fmtDur(to)}", "Screen timeout ${fmtDur(to)}"), "")
        val hz = try { c.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).refreshRate } catch (_: Exception) { 60f }
        val sRate = if (samsung) sys(cr, "refresh_rate_mode") ?: sec(cr, "refresh_rate_mode") else null
        if (hz > 61 || sRate == "1" || sRate == "2") out += Check(Lv.INFO, tr("높은 주사율 (${hz.toInt()}Hz)", "High refresh rate (${hz.toInt()} Hz)"), tr("부드럽지만 더 써요. 배터리가 급하면 '표준(60Hz)'으로.", "Smoother, but uses more. Switch to standard (60 Hz) when the battery is short."), disp)
        else out += Check(Lv.OK, tr("주사율 60Hz (표준)", "Refresh rate 60 Hz (standard)"), "")
        val night = (c.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val um = c.getSystemService(UiModeManager::class.java)
        if (!night && um.nightMode != UiModeManager.MODE_NIGHT_AUTO) out += Check(Lv.INFO, tr("다크 모드 꺼짐", "Dark mode is off"), tr("OLED 화면에서는 다크 모드가 화면 소모를 줄여요.", "On OLED screens dark mode uses less battery."), disp)
        val aod = sec(cr, "doze_always_on") ?: if (samsung) sys(cr, "aod_mode") else null
        if (aod == "1") {
            val tap = samsung && sys(cr, "aod_tap_to_show_mode") == "1"
            out += if (tap) Check(Lv.OK, tr("AOD: 탭해서 표시", "Always-on display: tap to show"), tr("필요할 때만 켜져서 괜찮아요.", "Only on when you need it, so that is fine.")) else Check(Lv.INFO, tr("AOD(항상 켜진 화면) 켜짐", "Always-on display is on"), tr("하루 몇 % 를 써요. '탭해서 표시'나 '예약'으로 줄일 수 있어요.", "Uses a few % a day. Tap to show or a schedule reduces it."), Intent(Settings.ACTION_SETTINGS))
        }
        try { if (c.getSystemService(android.app.WallpaperManager::class.java).wallpaperInfo != null)
            out += Check(Lv.INFO, tr("움직이는 배경 화면 사용 중", "Live wallpaper in use"), tr("정지 배경 화면이 덜 써요.", "A still wallpaper uses less."), Intent(Intent.ACTION_SET_WALLPAPER)) } catch (_: Exception) {}

        // 연결 · 검색
        val loc = try { c.getSystemService(LocationManager::class.java).isLocationEnabled } catch (_: Exception) { false }
        val locI = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
        if (glob(cr, "ble_scan_always_enabled") == "1") out += Check(Lv.WARN, tr("블루투스 검색 항상 켜짐", "Bluetooth scanning is always on"), tr("블루투스를 꺼도 위치 정확도를 위해 계속 검색해요. 위치 › 위치 서비스에서 끌 수 있어요.", "It keeps scanning for location accuracy even with Bluetooth off. Turn it off in Location › Location services."), locI)
        if (glob(cr, "wifi_scan_always_enabled") == "1") out += Check(Lv.INFO, tr("Wi-Fi 검색 항상 켜짐", "Wi-Fi scanning is always on"), tr("Wi-Fi 를 꺼도 계속 검색해요. 위치 › 위치 서비스에서 끌 수 있어요.", "It keeps scanning even with Wi-Fi off. Turn it off in Location › Location services."), locI)
        if (samsung && (sys(cr, "nearby_scanning_enabled") == "1" || glob(cr, "nearby_scanning_enabled") == "1"))
            out += Check(Lv.WARN, tr("근처 기기 검색 켜짐 (삼성)", "Nearby device scanning is on (Samsung)"), tr("주변 갤럭시 기기를 계속 찾아요. 설정 › 연결된 기기에서 끌 수 있어요.", "It keeps looking for Galaxy devices nearby. Turn it off in Settings › Connected devices."), Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
        if (loc) out += Check(Lv.INFO, tr("위치 켜짐", "Location is on"), tr("위치를 '항상' 쓰는 앱 ${fl?.bgLocation?.count { it in userPkgs } ?: 0}개. 필요 없는 앱은 '사용 중에만'으로.", "${fl?.bgLocation?.count { it in userPkgs } ?: 0} apps may always use your location. Set the ones that don't need it to “Only while using”."), locI)
        if (!android.content.ContentResolver.getMasterSyncAutomatically()) out += Check(Lv.OK, tr("자동 동기화 꺼짐", "Auto sync is off"), "")
        try {
            val tm = c.getSystemService(TelephonyManager::class.java)
            if (Build.VERSION.SDK_INT >= 28) tm.signalStrength?.level?.let { lv ->
                if (lv <= 1) out += Check(Lv.WARN, tr("휴대폰 신호 약함", "Weak mobile signal"), tr("신호가 약하면 모뎀이 세게 일해서 배터리가 빨리 닳아요. 실내에서는 Wi-Fi 통화 · Wi-Fi 를 쓰세요.", "With a weak signal the modem works harder and drains the battery. Use Wi-Fi or Wi-Fi calling indoors.")) }
        } catch (_: Exception) {}
        if (glob(cr, "stay_on_while_plugged_in")?.let { it != "0" } == true) out += Check(Lv.INFO, tr("충전 중 화면 켜짐 유지 (개발자 옵션)", "Screen stays on while charging (developer options)"), "", Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS))

        // 절전
        val pw = c.getSystemService(PowerManager::class.java)
        out += if (pw.isPowerSaveMode) Check(Lv.OK, tr("절전 모드 켜짐", "Battery saver is on"), "") else Check(Lv.INFO, tr("절전 모드 꺼짐", "Battery saver is off"), tr("급할 때 켜면 백그라운드 · 밝기 · 성능을 줄여요.", "Turn it on when you need to: it limits background work, brightness and speed."), Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        glob(cr, "adaptive_battery_management_enabled")?.let { if (it == "0") out += Check(Lv.WARN, tr("적응형 배터리 꺼짐", "Adaptive battery is off"), tr("잘 안 쓰는 앱을 자동으로 제한해 줘요.", "It limits apps you rarely use."), Intent(Intent.ACTION_POWER_USAGE_SUMMARY)) }

        // 백그라운드에서 오래 살 수 있는 앱
        fl?.let { f ->
            val unr = f.unrestricted.count { it in userPkgs && it != PKG }
            if (unr > 0) out += Check(if (unr > 8) Lv.WARN else Lv.INFO, tr("배터리 '제한 없음' 앱 ${unr}개", "${unr} apps with unrestricted battery"), tr("이 앱들은 절전 제한을 받지 않아요. 앱 탭의 '권한' 에서 확인하세요.", "These apps are exempt from battery limits. See Permissions in the Apps tab."),
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            val a = f.a11y.count { it != PKG }; if (a > 0) out += Check(Lv.INFO, tr("접근성 서비스 ${a}개 켜짐", "${a} accessibility services on"), tr("항상 실행돼요. 안 쓰는 건 끄세요.", "They always run. Turn off the ones you don't use."), Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        return out.sortedBy { when (it.lv) { Lv.BAD -> 0; Lv.WARN -> 1; Lv.INFO -> 2; Lv.OK -> 3 } }
    }
}
