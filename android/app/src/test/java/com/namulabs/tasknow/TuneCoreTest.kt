package com.namulabs.tasknow

import org.junit.Assert.*
import org.junit.Test

/** 시스템 튜닝 백업 · 복원 — 실제 기기 설정 대신 가짜 설정 저장소로 */
class TuneCoreTest {
    class FakeIo(val m: MutableMap<String, String?> = mutableMapOf(), val failPut: Set<String> = emptySet(), val unreadable: Set<String> = emptySet()) : SettingIo {
        override fun get(key: String): String? { if (key in unreadable) throw SecurityException("not readable"); return m[key] }
        override fun put(key: String, value: String) { if (key in failPut) throw SecurityException("no permission"); m[key] = value }
        override fun delete(key: String) { m.remove(key) }
    }
    class FakeBak : BackupStore {
        val m = mutableMapOf<String, String>()
        override fun get(key: String) = m[key]
        override fun set(key: String, raw: String) { m[key] = raw }
        override fun remove(key: String) { m.remove(key) }
        override fun keys() = m.keys.toSet()
    }

    @Test fun applyThenRestoreIsExact() {
        val io = FakeIo(mutableMapOf("window_animation_scale" to "1.0")); val b = FakeBak(); val t = TuneCore(io, b)
        t.apply(listOf("window_animation_scale" to "0.5", "transition_animation_scale" to "0.5"))
        assertEquals("0.5", io.m["window_animation_scale"]); assertEquals("0.5", io.m["transition_animation_scale"])
        assertTrue(t.hasBackup())
        assertEquals(emptyList<String>(), t.restoreAll())
        assertEquals("1.0", io.m["window_animation_scale"])
        assertFalse("원래 없던 키는 지워져야", io.m.containsKey("transition_animation_scale"))
        assertFalse(t.hasBackup())
    }

    @Test fun reapplyKeepsTrueOriginal() {
        val io = FakeIo(mutableMapOf("ble_scan_always_enabled" to "1")); val b = FakeBak(); val t = TuneCore(io, b)
        t.apply(listOf("ble_scan_always_enabled" to "0"))
        t.apply(listOf("ble_scan_always_enabled" to "0"))   // 두 번 켜도 백업은 처음 값
        t.restore(listOf("ble_scan_always_enabled"))
        assertEquals("1", io.m["ble_scan_always_enabled"])
    }

    @Test fun failedApplyRollsBack() {
        val io = FakeIo(mutableMapOf("a" to "1", "b" to "2"), failPut = setOf("b")); val b = FakeBak(); val t = TuneCore(io, b)
        try { t.apply(listOf("a" to "9", "b" to "9")); fail() } catch (_: SecurityException) {}
        assertEquals("1", io.m["a"]); assertEquals("2", io.m["b"])
    }

    @Test fun unreadableIsNotChanged() {
        val io = FakeIo(mutableMapOf("cached_apps_freezer" to "device_default"), unreadable = setOf("cached_apps_freezer")); val b = FakeBak(); val t = TuneCore(io, b)
        try { t.apply(listOf("cached_apps_freezer" to "enabled")); fail() } catch (_: SecurityException) {}
        assertEquals("device_default", io.m["cached_apps_freezer"]); assertFalse(t.hasBackup())
    }

    @Test fun failedRestoreKeepsBackupAndCommand() {
        val io = FakeIo(mutableMapOf("x" to "1")); val b = FakeBak(); val t = TuneCore(io, b)
        t.apply(listOf("x" to "0", "y" to "5"))
        val broken = TuneCore(FakeIo(io.m, failPut = setOf("x")), b)
        assertEquals(listOf("x"), broken.restoreAll())
        assertEquals("1", b.m["x"]); assertFalse(io.m.containsKey("y"))
        assertEquals("adb shell \"settings put global x 1\"", broken.restoreCommand())
    }

    @Test fun commandForMissingOriginal() {
        val b = FakeBak(); b.set("k", TuneCore.NONE); b.set("a", "0.5")
        assertEquals("adb shell \"settings put global a 0.5; settings delete global k\"", TuneCore(FakeIo(), b).restoreCommand())
    }
}
