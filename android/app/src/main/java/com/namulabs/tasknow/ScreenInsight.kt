package com.namulabs.tasknow

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private fun hm(t: Long) = SimpleDateFormat("HH:mm", Locale.US).format(Date(t))
private fun day(t: Long) = SimpleDateFormat(tr("M월 d일", "MMM d"), if (Say.ko) Locale.KOREA else Locale.US).format(Date(t))
private fun hours(h: Double) = fmtDur((h * 3_600_000).toLong())

// =================== 어젯밤 ===================
/** 한 줄 판정 (홈 · 어젯밤 화면) */
fun nightWord(n: Night, usual: Double?): Pair<String, Int> {
    val r = n.rate
    return when {
        n.charged -> tr("충전하며 보낸 밤", "Spent the night charging") to 0
        r == null -> tr("잔량 기록이 모자라요", "Not enough battery log") to 1
        DrainCalc.offVerdict(r).second == 2 -> tr("밤새 무언가 깨어 있었어요", "Something stayed awake all night") to 2
        usual != null && r > usual * 1.6 && r - usual > 0.3 -> tr("평소보다 많이 닳았어요", "Drained more than usual") to 1
        DrainCalc.offVerdict(r).second == 1 -> tr("조금 많이 닳았어요", "Drained a little too much") to 1
        else -> tr("조용한 밤이었어요", "A quiet night") to 0
    }
}

@Composable
fun NightHomeCard(open: () -> Unit) {
    val n = Hub.nights.firstOrNull() ?: return
    if (System.currentTimeMillis() - n.to > 36 * 3_600_000L) return
    val (word, lv) = nightWord(n, Nights.usualRate(n, Hub.nights))
    NowCard(tr("어젯밤", "Last night"), "${hm(n.from)} ~ ${hm(n.to)}", trailing = { NowButton(tr("자세히", "More"), onClick = open) }) {
        Text(word, color = lvColor(arrayOf(Lv.OK, Lv.WARN, Lv.BAD)[lv]), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        n.rate?.let { KV(tr("쓴 배터리", "Battery used"), "${f1(n.used!!)}% · " + tr("${f1(it)}%/시간", "${f1(it)}% per hour")) }
    }
}

fun LazyListScope.nightView(usageOk: Boolean, open: (String) -> Unit) {
    if (!usageOk) { item { val c = LocalContext.current
        NeedAccess(tr("사용 정보 접근 허용", "Allow usage access"), tr("화면이 언제 꺼지고 켜졌는지, 밤새 어떤 앱이 돌았는지 보려면 필요해요.", "Needed to see when the screen was off and which apps ran overnight."), tr("허용하러 가기", "Allow")) { c.go(Access.usageIntent()) } }; return }
    val all = Hub.nights
    if (all.isEmpty()) { item {
        NowCard(tr("어젯밤", "Last night")) { Hint(tr("밤 9시 ~ 낮 12시 사이에 화면이 세 시간 넘게 꺼져 있던 때를 찾아요. 아직 그런 밤의 기록이 없어요. 하룻밤 지나고 다시 보세요.",
            "Looks for more than three hours with the screen off between 9 pm and noon. There is no such night on record yet. Check again tomorrow.")) }
    }; return }
    item { NightCard(all, open) }
}

@Composable
private fun NightCard(all: List<Night>, open: (String) -> Unit) {
    val c = LocalContext.current; val p = LocalPal.current
    var pick by rememberSaveable { mutableIntStateOf(0) }
    val n = all.getOrNull(pick) ?: all.first(); val usual = Nights.usualRate(n, all)
    LaunchedEffect(all) { Hub.loadNightRuns(c) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Choice(all.mapIndexed { i, x -> if (i == 0 && System.currentTimeMillis() - x.to < 36 * 3_600_000L) tr("어젯밤", "Last night") else day(x.to) }, pick.coerceAtMost(all.lastIndex)) { pick = it }
        val (word, lv) = nightWord(n, usual)
        NowCard(word, "${hm(n.from)} ~ ${hm(n.to)} · " + tr("화면 꺼짐 ${fmtDur(n.ms)}", "screen off for ${fmtDur(n.ms)}")) {
            if (n.pctFrom != null && n.pctTo != null) KV(tr("잔량", "Level"), "${n.pctFrom.toInt()}% → ${n.pctTo.toInt()}%")
            n.rate?.let { r -> KV(tr("시간당 소모", "Drain per hour"), "${f1(r)}% · ${DrainCalc.offVerdict(r).first}", lvColor(arrayOf(Lv.OK, Lv.WARN, Lv.BAD)[lv])) }
            if (!n.charged) KV(tr("평소 밤", "Usual night"), usual?.let { tr("${f1(it)}%/시간", "${f1(it)}% per hour") } ?: tr("네 밤부터 알 수 있어요", "known after four nights"))
            if (n.charged) KV(tr("100% 로 꽂혀 있던 시간", "Plugged in at 100%"), fmtDur(n.fullMs), if (n.fullMs > 3 * 3_600_000L) p.warn else null)
            n.maxTemp?.let { KV(tr("가장 높은 온도", "Highest temperature"), "${f1(it.toDouble())}°C", if (it >= 40) p.danger else if (it >= 37) p.warn else null) }
            KV(tr("잠깐 켜진 화면", "Screen came on briefly"), tr("${n.wakes}회", "${n.wakes}×"))
            if (n.rate == null && !n.charged) Hint(tr("화면이 꺼질 때와 켜질 때 가까이에 잔량 기록이 없어서 소모를 계산하지 않았어요.", "There is no battery log close to when the screen went off and on, so the drain was not worked out."))
        }
        val runs = Hub.nightRuns
        NowCard(tr("밤새 돌던 앱", "Apps that kept running"), tr("화면이 꺼진 동안 백그라운드 서비스를 켜 둔 앱. 음악 · 알람 · 백업처럼 필요한 것도 있어요.", "Apps that kept a background service on with the screen off. Some are meant to, like music, alarms or backups.")) {
            if (runs == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else {
                val apps = remember(runs, n) { Nights.apps(n, all.filter { it !== n }, runs).take(10) }
                if (apps.isEmpty()) Hint(tr("5분 넘게 돈 앱이 없어요. Android 자체나 네트워크 대기가 쓴 것은 여기 나오지 않아요.", "No app ran for more than 5 minutes. What Android itself or the network standby used is not listed here."))
                apps.forEach { a ->
                    RowItem(Apps.label(c, a.pkg), when {
                        a.unusual -> tr("평소에는 ${fmtDur(a.usual!!)} — 이 밤에만 오래 돌았어요", "Usually ${fmtDur(a.usual!!)}. Much longer this night")
                        a.usual != null -> tr("평소 ${fmtDur(a.usual)}", "Usually ${fmtDur(a.usual)}")
                        else -> null
                    }, fmtDur(a.ms), if (a.unusual) p.warn else null, lead = { AppIcon(a.pkg, 30.dp) }, frac = a.ms.toFloat() / n.ms) { open(a.pkg) }
                }
            }
        }
    }
}

// =================== 바꾸기 전후 ===================
fun LazyListScope.changeView(usageOk: Boolean) {
    item { ChangeCard(usageOk) }
}

private class AppSides(val before: AppUse?, val after: AppUse?, val days: Double)

@Composable
private fun turnText(t: Turn): Pair<String, androidx.compose.ui.graphics.Color> { val p = LocalPal.current; return when (t) {
    Turn.BETTER -> tr("덜 닳아요", "Drains less") to p.ok; Turn.WORSE -> tr("더 닳아요", "Drains more") to p.danger
    Turn.SAME -> tr("비슷해요", "About the same") to p.text; Turn.UNKNOWN -> tr("아직 몰라요", "Not known yet") to p.sub } }

@Composable
private fun ChangeCard(usageOk: Boolean) {
    val c = LocalContext.current; val p = LocalPal.current
    var key by rememberSaveable { mutableStateOf("") }
    var add by remember { mutableStateOf(false) }
    LaunchedEffect(Hub.tick) { Hub.loadMarks(c) }
    val marks = Hub.marks
    val m = marks?.firstOrNull { "${it.t}|${it.name}" == key }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (m != null) {
            val cmp = remember(m, Hub.samples) { Changes.compare(Hub.samples, Hub.screenOn, m.t, System.currentTimeMillis()) }
            NowCard(m.name, "${Marks.kind(m)} · ${fmtTime(m.t)}", trailing = { NowButton(tr("목록", "List")) { key = "" } }) {
                val (offT, offC) = turnText(cmp.off); val (onT, onC) = turnText(cmp.on)
                fun rate(v: Double?, h: Double) = if (v == null) tr("기록 ${hours(h)}", "${hours(h)} of log") else tr("${f1(v)}%/시간", "${f1(v)}%/h")
                SectionTitle(tr("화면 꺼진 동안", "Screen off"))
                KV(tr("전 → 후", "Before → after"), "${rate(cmp.before.offRate, cmp.before.offH)} → ${rate(cmp.after.offRate, cmp.after.offH)}"); KV(tr("판정", "Result"), offT, offC)
                SectionTitle(tr("화면 켜진 동안", "Screen on"))
                KV(tr("전 → 후", "Before → after"), "${rate(cmp.before.onRate, cmp.before.onH)} → ${rate(cmp.after.onRate, cmp.after.onH)}"); KV(tr("판정", "Result"), onT, onC)
                if (cmp.off == Turn.UNKNOWN || cmp.on == Turn.UNKNOWN) Hint(tr("앞뒤로 화면 꺼진 시간 6시간, 켜진 시간 1시간 30분은 쌓여야 견줘요. 기다렸다가 다시 보세요.",
                    "Each side needs 6 hours with the screen off and 1.5 hours with it on. Check again later."))
                Hint(tr("앞뒤로 ${fmtDur(cmp.sideMs)}씩, 충전 중은 빼고 견줬어요. 그사이 쓰는 모습이 달라졌다면 그 차이도 섞여 있어요.",
                    "Compares ${fmtDur(cmp.sideMs)} on each side, without charging. If you used the phone differently, that is part of the difference too."))
            }
            m.pkg?.let { pkg ->
                val sides by produceState<AppSides?>(null, m) { value = if (!usageOk || cmp.sideMs < 6 * 3_600_000L) null else withContext(Dispatchers.Default) {
                    runCatching { AppSides(Usage.collect(c, m.t - cmp.sideMs, m.t).apps[pkg], Usage.collect(c, m.t, m.t + cmp.sideMs).apps[pkg], cmp.sideMs / 86_400_000.0) }.getOrNull() } }
                sides?.let { s ->
                    NowCard(tr("이 앱이 하루에 한 일", "What this app did per day"), tr("전 → 후", "Before → after")) {
                        fun d(v: Long?) = fmtDur(((v ?: 0L) / s.days).toLong())
                        fun b(v: Long?) = fmtBytes(((v ?: 0L) / s.days).toLong())
                        KV(tr("화면에서 사용", "Time on screen"), "${d(s.before?.fg)} → ${d(s.after?.fg)}")
                        KV(tr("화면 꺼진 동안 실행", "Running with the screen off"), "${d(s.before?.fgsOff)} → ${d(s.after?.fgsOff)}")
                        KV(tr("백그라운드 데이터", "Background data"), "${b(s.before?.bgBytes)} → ${b(s.after?.bgBytes)}")
                    }
                }
            }
            if (m.kind >= 2) NowButton(tr("이 표시 지우기", "Remove this mark")) { Marks.remove(c, m); key = ""; Hub.loadMarks(c) }
            return@Column
        }
        NowCard(tr("바꾸기 전과 후", "Before and after a change"), tr("앱을 새로 깔거나 업데이트한 뒤, 또는 설정을 바꾼 뒤 배터리가 달라졌는지 내 기록으로 견줘요.",
            "See from your own log whether the battery changed after you installed or updated an app or changed a setting.")) {
            NowButton(tr("지금 바꾼 것 적기", "Note a change now"), primary = true) { add = true }
            Hint(tr("예: 밝기를 낮췄어요, AOD 를 껐어요. 이 시각을 기준으로 전후를 견줄 수 있어요.", "For example: lowered the brightness, turned off the always-on display. This moment becomes the point to compare."))
        }
        NowCard(tr("최근 13일의 변화", "Changes in the last 13 days")) {
            if (marks == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else if (marks.isEmpty()) Hint(tr("새로 깔거나 업데이트한 앱이 없어요.", "No app was installed or updated."))
            marks?.take(60)?.forEach { x -> RowItem(x.name, Marks.kind(x), fmtTime(x.t), p.sub, lead = { AppIcon(x.pkg ?: PKG, 30.dp) }) { key = "${x.t}|${x.name}" } }
        }
    }
    if (add) {
        var name by remember { mutableStateOf("") }
        AlertDialog(onDismissRequest = { add = false }, containerColor = p.surface, title = { Text(tr("무엇을 바꿨나요?", "What did you change?")) },
            text = { OutlinedTextField(name, { name = it.take(40) }, singleLine = true, shape = CtlShape, placeholder = { Text(tr("예: AOD 끔", "e.g. always-on display off")) }) },
            dismissButton = { TextButton({ add = false }) { Text(tr("취소", "Cancel")) } },
            confirmButton = { TextButton({ Marks.add(c, name); add = false; Hub.loadMarks(c) }, enabled = Changes.clean(name).isNotEmpty()) { Text(tr("적기", "Note it")) } })
    }
}

// =================== 충전 버릇 ===================
@Composable
fun HabitCard() {
    val p = LocalPal.current; val h = remember(Hub.charges) { Habits.of(Hub.charges) }
    NowCard(tr("충전 버릇", "Charging habits"), tr("최근 14일의 충전에서 본 모습", "Seen in the charges of the last 14 days")) {
        if (h == null) { Hint(tr("5% 넘게 충전한 기록이 세 번 쌓이면 보여 드려요.", "Shown after three charges of more than 5%.")); return@NowCard }
        val (t, col) = when (h.tip) {
            Tip.HOT -> tr("자주 40°C 를 넘겨 충전해요. 케이스를 벗기거나, 충전하며 게임하는 일을 줄이면 배터리가 오래가요.", "Charging often goes over 40°C. Take off the case or play less while charging to make the battery last.") to p.danger
            Tip.STAYS_FULL -> tr("100% 인 채로 오래 꽂혀 있어요. 폰의 '배터리 보호'를 켜거나 일어날 때쯤 꽂아 보세요.", "It stays plugged in at 100% for long. Turn on battery protection on the phone or plug it in later.") to p.warn
            Tip.LOW -> tr("15% 아래로 내려간 뒤 충전할 때가 많아요. 조금 일찍 꽂으면 배터리가 덜 닳아요.", "You often charge only below 15%. Plugging in a little earlier is easier on the battery.") to p.warn
            Tip.TO_FULL -> tr("거의 늘 끝까지 채워요. 오래 나가지 않는 날은 80 ~ 90% 에서 뽑아도 충분해요.", "You nearly always charge to the top. On days near a charger, 80 to 90% is enough.") to p.info
            Tip.GOOD -> tr("배터리에 좋은 습관이에요. 지금처럼 하시면 돼요.", "Good habits for the battery. Keep going.") to p.ok
        }
        Text(t, color = col, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(4.dp))
        KV(tr("보통 꽂고 뽑는 잔량", "Usually from and to"), "${h.avgFrom}% → ${h.avgTo}%")
        KV(tr("95% 넘게 채운 충전", "Charged over 95%"), tr("${h.n}번 중 ${h.toFull}번", "${h.toFull} of ${h.n}"))
        KV(tr("15% 아래에서 꽂은 충전", "Plugged in below 15%"), tr("${h.n}번 중 ${h.low}번", "${h.low} of ${h.n}"))
        KV(tr("40°C 를 넘긴 충전", "Went over 40°C"), tr("${h.n}번 중 ${h.hot}번", "${h.hot} of ${h.n}"), if (h.hot > 0) p.warn else null)
        KV(tr("밤새 꽂아 둔 충전", "Plugged in overnight"), tr("${h.n}번 중 ${h.night}번", "${h.night} of ${h.n}"))
        KV(tr("100% 로 꽂혀 있던 시간", "Plugged in at 100%"), fmtDur(h.fullMs))
    }
}

// =================== 남은 시간 · 그때까지 버틸까 (실험실) ===================
@Composable
fun LeftLine(short: Boolean = false) {
    val l = Hub.left ?: return
    val at = System.currentTimeMillis() + (l.hours * 3_600_000).toLong()
    val day = Calendar.getInstance().let { a -> val b = Calendar.getInstance().apply { timeInMillis = at }; if (a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR)) "" else if (l.hours < 24) tr("내일 ", "tomorrow ") else "" }
    if (short) { KV(if (l.recent) tr("방금처럼 쓰면", "At this pace") else tr("평소처럼 쓰면", "Usual use"), tr("약 ${hours(l.hours)}", "about ${hours(l.hours)}")); return }
    KV(if (l.recent) tr("방금처럼 쓰면 (예상)", "At the current pace (estimate)") else tr("평소처럼 쓰면 (예상)", "With usual use (estimate)"),
        tr("약 ${hours(l.hours)}", "about ${hours(l.hours)}") + if (l.hours < 24) " · $day${hm(at)}" else "")
}

@Composable
fun PlanCard() {
    val p = LocalPal.current; val b = Hub.bat ?: return; val d = Hub.drain
    NowCard(tr("🧪 그때까지 버틸까", "🧪 Will it last until then?")) {
        val on = d?.onRate; val off = d?.offRate
        if (on == null || off == null) { Hint(tr("내 소모 속도를 아직 몰라요. 화면을 켜고 끈 기록이 이틀쯤 쌓이면 어림해 드려요.", "Your drain speed is not known yet. It takes about two days of log.")); return@NowCard }
        var ahead by rememberSaveable { mutableFloatStateOf(8f) }; var scr by rememberSaveable { mutableFloatStateOf(2f) }
        val now = System.currentTimeMillis()
        // 다음 정각부터 한 시간씩
        val at = Calendar.getInstance().apply { timeInMillis = now; set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); add(Calendar.HOUR_OF_DAY, ahead.toInt()) }.timeInMillis
        val total = (at - now) / 3_600_000.0; val use = scr.toDouble().coerceAtMost(total)
        val end = Lasts.plan(b.pct, on, off, total, use)
        KV(tr("언제까지", "Until"), "${if (Calendar.getInstance().get(Calendar.DAY_OF_YEAR) == Calendar.getInstance().apply { timeInMillis = at }.get(Calendar.DAY_OF_YEAR)) tr("오늘", "Today") else tr("내일", "Tomorrow")} ${hm(at)}")
        Slider(ahead, { ahead = it }, valueRange = 1f..24f, steps = 22)
        KV(tr("화면을 켜고 쓸 시간", "Screen time until then"), hours(use))
        Slider(scr, { scr = it }, valueRange = 0f..12f, steps = 23)
        if (end > 0) Text(tr("약 ${end.toInt()}% 남아요", "About ${end.toInt()}% left"), color = if (end < 15) p.warn else p.ok, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        else Text(tr("그 전에 꺼질 것 같아요", "It would run out before then"), color = p.danger, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Hint(tr("최근 7일의 속도(켜짐 ${f1(on)}% · 꺼짐 ${f1(off)}%/시간)로 셈했어요." + (if (b.charging) " 지금 충전기를 뽑는다고 봤어요." else ""),
            "Worked out from your last 7 days (${f1(on)}% on, ${f1(off)}% off per hour)." + (if (b.charging) " As if you unplugged it now." else "")))
    }
}
