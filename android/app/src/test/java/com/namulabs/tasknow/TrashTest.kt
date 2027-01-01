package com.namulabs.tasknow

import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** 휴지통 · 빈 폴더 · 중복: 사용자의 파일을 잃지 않는지 */
class TrashTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var root: File; private lateinit var base: File; private lateinit var index: File; private lateinit var down: File
    private var ready = true
    private fun box() = TrashBox(base, index, down, { ready })
    private fun f(path: String, text: String = path) = File(root, path).apply { parentFile!!.mkdirs(); writeText(text) }

    @Before fun set() { root = tmp.newFolder("sd"); base = File(root, ".TaskNowTrash"); index = File(tmp.newFolder("app"), "trash.json"); down = File(root, "Download") }

    @Test fun there_and_back() {
        val a = f("DCIM/a.jpg"); val b = box()
        val r = b.remove(listOf(a), true)
        assertEquals(listOf(a.path), r.gone); assertFalse(a.exists()); assertEquals(1, b.list().size)
        val back = b.restore(b.list())
        assertEquals(a.absolutePath, back.values.single()); assertEquals("DCIM/a.jpg", a.readText()); assertTrue(b.list().isEmpty())
    }

    @Test fun restoring_never_overwrites() {
        val b = box()
        for (i in 1..3) { b.remove(listOf(f("x/.hidden", "h$i"), f("x/noext", "n$i"), f("x/a.b.txt", "t$i")), true) }
        f("x/noext", "new")
        b.restore(b.list())
        val all = File(root, "x").listFiles()!!.associate { it.name to it.readText() }
        assertEquals(10, all.size); assertEquals("new", all["noext"])
        assertEquals(setOf("h1", "h2", "h3", "n1", "n2", "n3", "t1", "t2", "t3", "new"), all.values.toSet())
        assertTrue(all.keys.toString(), "a.b (2).txt" in all.keys)
    }

    @Test fun broken_or_lost_index_finds_the_files_again() {
        val b = box(); b.remove(listOf(f("a/one.txt"), f("a/two.txt")), true)
        for (bad in listOf("", "[{", "[1,2,{\"id\":3}]")) { index.writeText(bad); assertEquals(bad, 2, box().list().size) }
        index.delete()
        val l = box().list(); assertEquals(setOf("one.txt", "two.txt"), l.map { File(it.orig).name }.toSet())
        assertTrue(l.all { File(it.orig).parentFile == down })
        assertEquals("not thrown away at once although the file is old", 0, l.count { System.currentTimeMillis() - it.time > 86_400_000 })
        box().restore(l); assertEquals("a/one.txt", File(down, "one.txt").readText())
    }

    @Test fun killed_between_list_and_move_loses_nothing() {
        val a = f("a/keep.txt"); val b = box(); b.remove(listOf(f("a/old.txt")), true)
        // 목록에는 적었는데 옮기기 전에 꺼진 모습
        val arr = org.json.JSONArray(index.readText()); arr.put(org.json.JSONObject().put("id", "zz").put("orig", a.path).put("path", File(base, "zz_keep.txt").path).put("size", 1).put("time", 1))
        index.writeText(arr.toString())
        assertEquals(1, box().list().size); assertTrue(a.exists())
    }

    @Test fun without_a_list_nothing_is_moved() {
        val a = f("a/x.txt"); index.parentFile!!.deleteRecursively()
        try { box().remove(listOf(a), true); fail() } catch (_: Exception) {}
        assertTrue(a.exists())
    }

    @Test fun storage_away_for_a_moment_keeps_the_list() {
        val b = box(); b.remove(listOf(f("a/x.txt")), true); val away = File(root.parentFile, "away")
        base.renameTo(away); ready = false
        assertTrue(b.list().isEmpty()); b.purge(emptyList()); b.restore(emptyList())
        away.renameTo(base); ready = true
        assertEquals(File(root, "a/x.txt").path, b.list().single().orig)
    }

    @Test fun a_changed_list_cannot_reach_other_files() {
        val a = f("a/mine.txt"); base.mkdirs()
        index.writeText("[{\"id\":\"1\",\"orig\":\"${down.path.replace("\\", "/")}/z\",\"path\":\"${a.path.replace("\\", "/")}\",\"size\":1,\"time\":1}]")
        val b = box(); assertTrue(b.list().isEmpty()); b.purge(listOf(TrashItem("1", "z", a.path, 1, 1)))
        assertTrue(a.exists())
    }

    @Test fun long_names_fit() {
        val n = "가".repeat(80) + ".jpeg"
        val s = TrashBox.shortName("abcdef_", n); assertTrue(s.toByteArray().size <= 250); assertTrue(s.endsWith(".jpeg"))
        assertEquals("p_short.txt", TrashBox.shortName("p_", "short.txt"))
        assertTrue(TrashBox.shortName("p_", "😀".repeat(70)).none { it == '\uFFFD' || it == '?' })
    }

    @Test fun only_empty_folders_go() {
        File(root, "e/a/b").mkdirs(); assertTrue(TrashBox.removeEmpty(File(root, "e"))); assertFalse(File(root, "e").exists())
        f("n/a/b/new.txt"); File(root, "n/c").mkdirs()
        val r = box().remove(listOf(File(root, "n")), true)
        assertEquals(1, r.failed); assertTrue(File(root, "n/a/b/new.txt").exists()); assertTrue(File(root, "n/c").exists())
    }

    @Test fun last_copy_always_stays() {
        val g = listOf(f("1.bin", "same"), f("2.bin", "same"), f("3.bin", "same"))
        assertEquals(g.drop(1), Copies.mayGo(g, g.map { it.path }.toSet(), g[0]))
        assertEquals(listOf(g[0]), Copies.mayGo(g, setOf(g[0].path), g[0]))
        g[1].writeText("diff"); g[2].delete()
        assertTrue("the remaining one changed", Copies.mayGo(g, setOf(g[0].path), g[0]).isEmpty())
        g[1].delete(); assertTrue("the remaining one is gone", Copies.mayGo(g, setOf(g[0].path), g[0]).isEmpty())
    }
    @Test fun same_compares_every_byte() {
        val x = ByteArray(300_000) { (it % 251).toByte() }; val a = File(root, "a"); val b = File(root, "b"); a.writeBytes(x); b.writeBytes(x)
        assertTrue(Copies.same(a, b)); x[299_999] = 7; b.writeBytes(x); assertFalse(Copies.same(a, b))
    }

    @Test fun safe_write_keeps_the_old_text_on_failure() {
        val t = File(root, "log.csv"); writeSafely(t, "one"); writeSafely(t, "two"); assertEquals("two", t.readText())
        File(root, "log.csv.tmp").mkdirs(); File(root, "log.csv.tmp/x").writeText("blocks")
        try { writeSafely(t, "three"); fail() } catch (_: Exception) {}
        assertEquals("two", t.readText())
    }

    @Test fun scan_survives_very_deep_folders_and_finds_empty_ones() {
        var d = root; val names = if (File.separatorChar == '\\') 60 else 900
        repeat(names) { d = File(d, "d"); d.mkdir() }
        File(d, "x.txt").writeText("12345"); File(root, "empty/inner").mkdirs(); File(root, "full").mkdirs(); File(root, "full/y").writeText("1")
        val r = Scanner.scan(root) {}
        assertEquals(6L, r.root.size); assertEquals(2, r.root.files); assertEquals(listOf("empty"), r.emptyDirs.map { it.name })
    }

    @Test fun shell_gets_package_names_only() {
        assertEquals("am kill com.a.b; am kill x_1", Mem.killScript(listOf("com.a.b", "a; rm -rf /sdcard", "\$(id)", "x_1", "a b", "")))
        assertEquals(setOf("com.a", "NAME", ""), Mem.running("NAME\n com.a:remote\ncom.a\n"))
    }
    @Test fun file_names_are_harmless() {
        assertEquals("a_b_c", fileSafe("a/b\\c")); assertEquals("file", fileSafe(" .. ")); assertEquals("x_y", fileSafe("x\u202Ey")); assertEquals(60, fileSafe("q".repeat(300)).length)
    }
}
