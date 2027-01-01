package com.namulabs.tasknow

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Now 앱 공통 '심플 라이트 · 심플 다크' 팔레트. 포인트 색만 TaskNow 청록. */
class Pal(
    val dark: Boolean, val window: Color, val surface: Color, val surface2: Color, val border: Color,
    val text: Color, val sub: Color, val accent: Color, val selBg: Color, val selText: Color, val danger: Color,
    val warn: Color, val ok: Color, val info: Color,
)
private fun c(rgb: Long) = Color(0xFF000000 or rgb)
val SimpleLight = Pal(false, c(0xF5F6FA), c(0xFFFFFF), c(0xF0F1F6), c(0xE3E5EC), c(0x15171C), c(0x6A6F7E),
    c(0x6B3FD4), c(0xF0EBFB), c(0x5A34B5), c(0xDC3545), c(0xD98E00), c(0x2E9E4F), c(0x2F74D0))
val SimpleDark = Pal(true, c(0x111215), c(0x1B1C21), c(0x24262D), c(0x2E3038), c(0xECECF1), c(0x9A9CAA),
    c(0xA286E4), c(0x252136), c(0xFFFFFF), c(0xFF5D6C), c(0xF2B035), c(0x4CC87A), c(0x6AA8FF))
/** 켤 때 나오는 'Android 개발자 확인' 안내의 색 (설정 '안내 다시 보기'도 같이 씀) */
internal fun warnLook(c: android.content.Context) = (if (when (Prefs.theme) { "dark" -> true; "light" -> false; else -> NowBoot.systemDark(c) }) SimpleDark else SimpleLight).let { FreeDroidWarn.Look(it.surface.toArgb(), it.text.toArgb(), it.sub.toArgb(), it.border.toArgb(), it.accent.toArgb(), 16f) }
val LocalPal = staticCompositionLocalOf { SimpleDark }
val CardShape = RoundedCornerShape(16.dp)
val CtlShape = RoundedCornerShape(11.dp)

fun scheme(p: Pal) = if (p.dark)
    darkColorScheme(primary = p.accent, onPrimary = c(0x101114), primaryContainer = p.selBg, onPrimaryContainer = p.selText,
        secondaryContainer = p.selBg, onSecondaryContainer = p.selText,
        background = p.window, onBackground = p.text, surface = p.window, onSurface = p.text, surfaceContainer = p.surface,
        surfaceVariant = p.surface2, onSurfaceVariant = p.sub, outline = p.border, outlineVariant = p.border, error = p.danger)
else lightColorScheme(primary = p.accent, onPrimary = Color.White, primaryContainer = p.selBg, onPrimaryContainer = p.selText,
        secondaryContainer = p.selBg, onSecondaryContainer = p.selText,
        background = p.window, onBackground = p.text, surface = p.window, onSurface = p.text, surfaceContainer = p.surface,
        surfaceVariant = p.surface2, onSurfaceVariant = p.sub, outline = p.border, outlineVariant = p.border, error = p.danger)

@Composable
fun NowTheme(dark: Boolean, content: @Composable () -> Unit) {
    val pal = if (dark) SimpleDark else SimpleLight
    CompositionLocalProvider(LocalPal provides pal) {
        MaterialTheme(colorScheme = scheme(pal), shapes = Shapes(extraSmall = CtlShape, small = CtlShape, medium = CardShape, large = CardShape)) {
            Surface(Modifier.fillMaxSize(), color = pal.window) { content() }
        }
    }
}

@Composable
fun NowCard(title: String? = null, sub: String? = null, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null,
            content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPal.current
    Surface(modifier.fillMaxWidth(), shape = CardShape, color = p.surface, border = if (p.dark) null else BorderStroke(1.dp, p.border)) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (title != null || trailing != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    title?.let { Text(it, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = p.text) }
                    sub?.let { Text(it, fontSize = 13.sp, color = p.sub) }
                }
                trailing?.invoke()
            } else sub?.let { Text(it, fontSize = 13.sp, color = p.sub) }
            if (title != null || sub != null) Spacer(Modifier.height(2.dp))
            content()
        }
    }
}

@Composable
fun NowButton(text: String, primary: Boolean = false, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    val p = LocalPal.current
    if (primary) Button(onClick = onClick, shape = CtlShape, modifier = modifier, enabled = enabled,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)) { Text(text, fontWeight = FontWeight.Bold, maxLines = 1) }
    else OutlinedButton(onClick = onClick, shape = CtlShape, modifier = modifier, enabled = enabled, border = BorderStroke(1.dp, p.border),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)) { Text(text, color = if (enabled) p.text else p.sub, maxLines = 1) }
}

/** 버튼 여러 개를 가로로 (넘치면 가로 스크롤) */
@Composable
fun BtnRow(content: @Composable RowScope.() -> Unit) =
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), content = content)

@Composable
fun KV(k: String, v: String, vColor: Color? = null) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Text(k, color = p.sub, fontSize = 14.sp, modifier = Modifier.weight(1f, fill = false).padding(end = 10.dp))
        // 값이 길면(커널 · OpenGL 버전 등) 오른쪽 몫 안에서 줄바꿈 — 이름이 글자 단위로 쪼개지지 않게
        Text(v, color = vColor ?: p.text, fontSize = 14.sp, fontWeight = FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.weight(1f, fill = false))
    }
}

@Composable
fun Meter(frac: Float, color: Color? = null, height: Dp = 8.dp) {
    val p = LocalPal.current
    Box(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)).background(p.surface2)) {
        Box(Modifier.fillMaxWidth(frac.coerceIn(0f, 1f)).fillMaxHeight().clip(RoundedCornerShape(height / 2)).background(color ?: p.accent))
    }
}

/** 여러 색 조각 막대 (값, 색) */
@Composable
fun SegBar(parts: List<Pair<Float, Color>>, height: Dp = 12.dp) {
    val p = LocalPal.current
    val total = parts.sumOf { it.first.toDouble() }.toFloat().coerceAtLeast(1e-6f)
    Row(Modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(height / 2)).background(p.surface2)) {
        for ((v, col) in parts) if (v > 0f) Box(Modifier.weight(v / total).fillMaxHeight().background(col))
    }
}

@Composable
fun Dot(color: Color, size: Dp = 9.dp) = Box(Modifier.size(size).clip(CircleShape).background(color))

@Composable
fun Legend(color: Color, text: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Dot(color); Spacer(Modifier.width(6.dp)); Text(text, fontSize = 13.sp, color = LocalPal.current.text)
}

@Composable
fun Pill(text: String, color: Color) {
    Text(text, color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(color.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 2.dp))
}

/** 칩 하나 고르기 */
@Composable
fun Choice(options: List<String>, sel: Int, onSel: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEachIndexed { i, o -> FilterChip(selected = i == sel, onClick = { onSel(i) }, label = { Text(o, fontSize = 13.sp) }, shape = CtlShape) }
    }
}

@Composable
fun SectionTitle(t: String) = Text(t, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = LocalPal.current.sub,
    modifier = Modifier.padding(start = 4.dp, top = 6.dp))

@Composable
fun Hint(t: String) = Text(t, fontSize = 12.5.sp, color = LocalPal.current.sub, lineHeight = 17.sp)

@Composable
fun RowItem(title: String, sub: String? = null, right: String? = null, rightColor: Color? = null, lead: (@Composable () -> Unit)? = null,
            frac: Float? = null, onClick: (() -> Unit)? = null) {
    val p = LocalPal.current
    Row(Modifier.fillMaxWidth().clip(CtlShape).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        lead?.let { it(); Spacer(Modifier.width(10.dp)) }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, color = p.text, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                right?.let { Spacer(Modifier.width(8.dp)); Text(it, color = rightColor ?: p.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold) }
            }
            sub?.let { Text(it, color = p.sub, fontSize = 12.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 16.sp) }
            frac?.let { Spacer(Modifier.height(4.dp)); Meter(it, height = 5.dp) }
        }
    }
}

/** 시간-값 선 그래프. xs·ys 는 같은 길이, seg(i) 가 true 면 그 구간을 강조색(충전 중 등)으로 */
@Composable
fun LineChart(xs: List<Long>, ys: List<Float>, yMin: Float, yMax: Float, x0: Long, x1: Long, height: Dp = 140.dp,
              hl: ((Int) -> Boolean)? = null, hlColor: Color? = null, shade: List<LongArray> = emptyList()) {
    val p = LocalPal.current
    val line = p.accent; val hc = hlColor ?: p.info; val grid = p.border; val sh = p.sub.copy(alpha = 0.10f)
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val w = size.width; val h = size.height
        fun X(t: Long) = ((t - x0).toFloat() / (x1 - x0).coerceAtLeast(1)) * w
        fun Y(v: Float) = h - ((v - yMin) / (yMax - yMin).coerceAtLeast(1e-6f)) * h
        for (s in shade) { val a = X(maxOf(s[0], x0)); val b = X(minOf(s[1], x1)); if (b > a) drawRect(sh, Offset(a, 0f), Size(b - a, h)) }
        for (k in 0..4) { val y = h * k / 4f; drawLine(grid, Offset(0f, y), Offset(w, y), 1f) }
        if (xs.size < 2) return@Canvas
        for (i in 1 until xs.size) {
            val col = if (hl?.invoke(i) == true) hc else line
            drawLine(col, Offset(X(xs[i - 1]), Y(ys[i - 1])), Offset(X(xs[i]), Y(ys[i])), 5f, cap = StrokeCap.Round)
        }
    }
}

/** 실시간 값 그래프 (최근 N 개) */
@Composable
fun Spark(vals: List<Float>, max: Float, height: Dp = 70.dp, color: Color? = null) {
    val p = LocalPal.current; val col = color ?: p.accent
    Canvas(Modifier.fillMaxWidth().height(height)) {
        if (vals.size < 2) return@Canvas
        val w = size.width; val h = size.height; val n = vals.size
        val path = Path()
        vals.forEachIndexed { i, v -> val x = w * i / (n - 1); val y = h - (v / max.coerceAtLeast(1e-6f)).coerceIn(0f, 1f) * h
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
        drawPath(path, col, style = Stroke(4f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val fill = Path().apply { addPath(path); lineTo(w, h); lineTo(0f, h); close() }
        drawPath(fill, col.copy(alpha = 0.12f))
    }
}

/** 원형 게이지 */
@Composable
fun Ring(frac: Float, size: Dp = 84.dp, color: Color? = null, center: @Composable () -> Unit) {
    val p = LocalPal.current; val col = color ?: p.accent
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val st = 9.dp.toPx(); val r = Size(this.size.width - st, this.size.height - st)
            drawArc(p.surface2, -90f, 360f, false, Offset(st / 2, st / 2), r, style = Stroke(st))
            drawArc(col, -90f, 360f * frac.coerceIn(0f, 1f), false, Offset(st / 2, st / 2), r, style = Stroke(st, cap = StrokeCap.Round))
        }
        center()
    }
}
