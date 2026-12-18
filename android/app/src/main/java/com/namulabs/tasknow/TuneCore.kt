package com.namulabs.tasknow

/**
 * 시스템 튜닝 실험의 백업 · 적용 · 복원 (Android 와 무관한 순수 로직 — 가짜 설정으로 단위 시험).
 * 규칙: 바꾸기 전에 원래 값을 백업 (이미 백업이 있으면 덮어쓰지 않음 → 몇 번을 켜도 진짜 원래 값 유지),
 * 끄면 백업한 값으로 정확히 되돌리고(원래 없던 값은 지움) 그 키의 백업을 지운다. 되돌리지 못한 키는 백업을 남긴다.
 */
interface SettingIo {
    /** 지금 값 (없으면 null). 읽지 못하면 예외 — 원래 값을 모르면 바꾸지 않는다 */
    fun get(key: String): String?
    fun put(key: String, value: String)
    /** 원래 없던 값으로 되돌리기 */
    fun delete(key: String)
}

interface BackupStore {
    fun get(key: String): String?
    fun set(key: String, raw: String)
    fun remove(key: String)
    fun keys(): Set<String>
}

class TuneCore(private val io: SettingIo, private val bak: BackupStore) {
    companion object { const val NONE = "\u0000none" }

    /** 바꿀 값 목록 적용. 하나라도 실패하면 이번 목록을 모두 원래대로 돌리고 예외를 그대로 던진다 */
    fun apply(changes: List<Pair<String, String>>) {
        try {
            for ((k, v) in changes) {
                if (bak.get(k) == null) bak.set(k, io.get(k) ?: NONE)
                io.put(k, v)
            }
        } catch (e: Throwable) {
            restore(changes.map { it.first })
            throw e
        }
    }

    /** 백업한 원래 값으로 복원. 되돌리지 못한 키 목록 (백업 남음) */
    fun restore(keys: Collection<String>): List<String> {
        val failed = mutableListOf<String>()
        for (k in keys) {
            val raw = bak.get(k) ?: continue
            try { if (raw == NONE) io.delete(k) else io.put(k, raw); bak.remove(k) } catch (_: Throwable) { failed += k }
        }
        return failed
    }

    fun restoreAll(): List<String> = restore(bak.keys())

    fun hasBackup() = bak.keys().isNotEmpty()

    /** 앱 없이 PC 에서 되돌리는 adb 명령 (앱을 지운 뒤 · 데이터를 지우기 전 대비). 백업이 없으면 null */
    fun restoreCommand(): String? {
        val ks = bak.keys().sorted()
        if (ks.isEmpty()) return null
        return "adb shell \"" + ks.joinToString("; ") { k ->
            val raw = bak.get(k)
            if (raw == null || raw == NONE) "settings delete global $k" else "settings put global $k ${shellQuote(raw)}"
        } + "\""
    }

    private fun shellQuote(s: String) = if (s.all { it.isLetterOrDigit() || it in "._-" }) s else "'" + s.replace("'", "'\\''") + "'"
}
