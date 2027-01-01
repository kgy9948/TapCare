package com.namulabs.tasknow

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import rikka.shizuku.Shizuku

/**
 * Shizuku 로 정밀 분석 허용: PC 의 adb 대신, 폰 안의 Shizuku(무선 디버깅 · 루트로 시작)가 셸 권한으로
 * ADB_GRANT 와 같은 명령(pm grant DUMP · PACKAGE_USAGE_STATS)을 한 번 실행한다. 허용은 앱을 지우기 전까지 유지되므로
 * 그다음부터는 Shizuku 가 꺼져 있어도 정밀 분석이 그대로 동작한다.
 */
object ShizukuGrant {
    const val SHIZUKU_PKG = "moe.shizuku.privileged.api"
    const val SHIZUKU_URL = "https://shizuku.rikka.app/download/"
    private const val REQ = 4711
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val PERMS = listOf("android.permission.DUMP", "android.permission.PACKAGE_USAGE_STATS")

    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)

    enum class State { NOT_INSTALLED, NOT_RUNNING, NEED_PERMISSION, READY }

    fun installed(c: Context) = runCatching { c.packageManager.getPackageInfo(SHIZUKU_PKG, 0) }.isSuccess

    fun state(c: Context): State = when {
        !runCatching { Shizuku.pingBinder() }.getOrDefault(false) -> if (installed(c)) State.NOT_RUNNING else State.NOT_INSTALLED
        runCatching { Shizuku.isPreV11() }.getOrDefault(true) -> State.NOT_RUNNING   // 너무 옛 Shizuku
        runCatching { Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED }.getOrDefault(false) -> State.READY
        else -> State.NEED_PERMISSION
    }

    private val listener = Shizuku.OnRequestPermissionResultListener { code, result ->
        if (code != REQ) return@OnRequestPermissionResultListener
        if (result == PackageManager.PERMISSION_GRANTED) pending?.let { ctx -> pendingAction?.invoke(ctx) ?: grant(ctx) }
        else { busy = false; message = tr("Shizuku 에서 TapCare 를 허용하지 않았어요.", "Shizuku did not allow TapCare.") }
        pending = null; pendingAction = null
    }
    private var pending: Context? = null
    private var pendingAction: ((Context) -> Unit)? = null
    private var listening = false

    /** 버튼: 상태에 따라 Shizuku 받기 · 열기 · 권한 요청 · 허용 실행. action 이 있으면 정밀 분석 허용 대신 그것 (실험실의 시스템 설정 권한) */
    fun run(c: Context, action: ((Context) -> Unit)? = null) {
        message = null
        when (state(c)) {
            State.NOT_INSTALLED -> c.go(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$SHIZUKU_PKG")), Intent(Intent.ACTION_VIEW, Uri.parse(SHIZUKU_URL)))
            State.NOT_RUNNING -> {
                message = tr("Shizuku 앱에서 먼저 '시작'을 누른 뒤 돌아와 다시 누르세요 (무선 디버깅으로 시작).", "Press Start in the Shizuku app first (wireless debugging), then come back and try again.")
                c.packageManager.getLaunchIntentForPackage(SHIZUKU_PKG)?.let { c.go(it) }
            }
            State.NEED_PERMISSION -> {
                if (!listening) { Shizuku.addRequestPermissionResultListener(listener); listening = true }
                pending = c.applicationContext; pendingAction = action; busy = true
                runCatching { Shizuku.requestPermission(REQ) }.onFailure { busy = false; message = tr("Shizuku 권한을 요청하지 못했어요: ${it.message}", "Could not ask Shizuku: ${it.message}") }
            }
            State.READY -> action?.invoke(c.applicationContext) ?: grant(c.applicationContext)
        }
    }

    private fun grant(c: Context) {
        busy = true
        scope.launch {
            val err = withContext(Dispatchers.IO) {
                PERMS.mapNotNull { perm ->
                    val (code, out) = exec("pm", "grant", c.packageName, perm)
                    if (code == 0) null else "$perm: ${out.ifBlank { tr("코드 $code", "code ${code}") }}"
                } + listOfNotNull(exec("appops", "set", c.packageName, "GET_USAGE_STATS", "allow").let { (code, out) -> if (code == 0) null else "appops: $out" })
            }
            busy = false
            val ok = Access.dump(c)
            message = if (ok) tr("정밀 분석을 허용했어요. 이제 Shizuku 를 꺼도 계속 쓸 수 있어요.", "Deep analysis is allowed. It keeps working even if you close Shizuku.")
                      else tr("허용하지 못했어요", "Could not get the permission") + (if (err.isNotEmpty()) ": " + err.joinToString(" · ").take(200) else ".")
            Hub.tick++
            if (ok) Hub.refreshBattery(c)
        }
    }

    /** Shizuku 셸(uid 2000)로 명령 실행 → (종료 코드, 출력). Shizuku API 13 은 newProcess 를 숨겨 두어 리플렉션으로 부른다 */
    fun exec(vararg cmd: String): Pair<Int, String> = try {
        val m = Shizuku::class.java.getDeclaredMethod("newProcess", Array<String>::class.java, Array<String>::class.java, String::class.java)
        m.isAccessible = true
        val p = m.invoke(null, arrayOf(*cmd), null, null) as Process
        val out = (p.inputStream.bufferedReader().readText() + p.errorStream.bufferedReader().readText()).trim()
        p.waitFor() to out
    } catch (e: Throwable) {
        -1 to ((e.cause ?: e).message ?: e.javaClass.simpleName)
    }
}

/** 'Shizuku 로 허용' 버튼 + 결과 글 (ADB 명령 안내 옆에 둔다) */
@Composable
fun ShizukuButton() {
    val c = LocalContext.current
    val t = Hub.tick   // 화면으로 돌아오면 상태를 다시 본다
    val st = androidx.compose.runtime.remember(t, ShizukuGrant.busy) { ShizukuGrant.state(c) }
    val label = when (st) {
        ShizukuGrant.State.NOT_INSTALLED -> tr("Shizuku 받기", "Get Shizuku")
        ShizukuGrant.State.NOT_RUNNING -> tr("Shizuku 열기", "Open Shizuku")
        else -> if (ShizukuGrant.busy) tr("허용하는 중…", "Allowing…") else tr("Shizuku 로 허용", "Allow with Shizuku")
    }
    NowButton(label, primary = st == ShizukuGrant.State.READY || st == ShizukuGrant.State.NEED_PERMISSION, enabled = !ShizukuGrant.busy) { ShizukuGrant.run(c) }
}

@Composable
fun ShizukuNote() {
    ShizukuGrant.message?.let { Hint(it) }
}
