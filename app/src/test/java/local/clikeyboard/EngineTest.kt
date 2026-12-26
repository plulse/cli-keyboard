package local.clikeyboard

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** The real kanji engine, on this computer. Skipped until tools/engine.sh has been run. GitHub skips it too, because its virtual phone has the engine. */
class EngineTest {
    private val folder = File("../build/engine").absoluteFile
    private val learned = Files.createTempDirectory("mozc").toFile()
    private lateinit var run: Process
    private lateinit var mozc: Mozc

    @Before fun start() {
        assumeTrue("run tools/engine.sh first", File(folder, "loader").exists())
        open()
    }
    private fun open() {
        val b = ProcessBuilder("$folder/linker64", "$folder/loader", File("../phone/lib/x86_64/libmozc.so").canonicalPath, File("src/main/assets/mozc.data").canonicalPath, learned.path)
        b.environment()["LD_LIBRARY_PATH"] = folder.path; b.redirectErrorStream(true)
        run = b.start()
        val to = run.outputStream.bufferedWriter(); val from = run.inputStream.bufferedReader()
        // Anything it says before that is a complaint.
        val said = generateSequence { from.readLine() }.takeWhile { it != "ready" }.toList()
        assertTrue("the engine didn't start: $said", run.isAlive)
        mozc = Mozc { b -> to.write(b.joinToString("") { "%02x".format(it) } + "\n"); to.flush(); from.readLine().chunked(2).map { it.toInt(16).toByte() }.toByteArray() }
    }
    @After fun stop() { if (::run.isInitialized) run.destroy(); learned.deleteRecursively() }

    private fun first(kana: String) = mozc.convert(kana).first().text
    private fun furigana(s: String) = Furigana.read(s, mozc::reading).joinToString("") { if (it.reading == null) it.text else "${it.text}[${it.reading}]" }

    @Test fun kanaToKanji() {
        assertEquals("今日", first("きょう")); assertTrue(mozc.convert("かんじ").any { it.text == "漢字" })
    }
    @Test fun smallAndVoicedKanaCanBeLeftOut() {
        for ((typed, want) in mapOf("がつこう" to "学校", "きよう" to "今日", "ありかとう" to "ありがとう", "ちよつと" to "ちょっと", "にほんこ" to "日本語")) mozc.convert(typed).take(3).let { l -> assertTrue("$typed gives ${l.map { it.text }}", l.any { it.text == want && it.used == typed.length }) }
        val part = mozc.convert("とうきようへいきました"); part.filter { it.text == "東京" }.forEach { assertEquals("only とうきよう is used", 5, it.used) }
        assertTrue("${part.map { it.text }}", part.any { it.text == "東京" })
        // What was typed in full still comes first.
        assertEquals("後半", first("こうはん")); assertEquals("柿", mozc.convert("かき").first { it.text == "柿" }.text); assertTrue(mozc.convert("かき").take(5).none { it.text == "鍵" })
    }
    @Test fun remembersWhatWasPicked() {
        val all = mozc.convert("こうじょう"); val other = all.drop(1).first { it.used == 5 && Furigana.has(it.text) }
        mozc.chosen(other); assertEquals(other.text, first("こうじょう"))
        mozc.save(); run.outputStream.close(); run.waitFor(); open(); assertEquals("after a restart", other.text, first("こうじょう"))
        mozc.forgetAll(); assertEquals(all[0].text, first("こうじょう"))
    }
    @Test fun readsKanji() {
        for ((text, want) in mapOf(
            "今日" to "今日[きょう]", "母は元気" to "母[はは]は元気[げんき]", "取り扱い説明書" to "取[と]り扱[あつか]い説明書[せつめいしょ]", "三ヵ所" to "三ヵ所[さんかしょ]",
            "ＡＢＣ株式会社" to "ＡＢＣ株式会社[かぶしきがいしゃ]", "iPhoneを買う" to "iPhoneを買[か]う", "50%引き" to "50%引[ひ]き", "笑顔😀です" to "笑顔[えがお]😀です",
            "2026年12月26日" to "2026年[ねん]12月[がつ]26日[26にち]", "改行した\nあり方" to "改行[かいぎょう]した\nあり方[かた]",
            "溶接工場で鋼板を切断して下さい。" to "溶接工場[ようせつこうじょう]で鋼板[こうはん]を切断[せつだん]して下[くだ]さい。",
        )) assertEquals(want, furigana(text))
        val long = "吾輩は猫である。名前はまだ無い。どこで生れたかとんと見当がつかぬ。".repeat(9)
        assertEquals("わがはいはねこである。なまえはまだない。どこでうまれたかとんとけんとうがつかぬ。".repeat(9), Furigana.plain(Furigana.read(long, mozc::reading)))
    }
    @Test fun readingChangesNothing() {
        val before = mozc.convert("こうはん").map { it.text }; repeat(5) { mozc.reading("鋼板") }
        assertEquals(before, mozc.convert("こうはん").map { it.text })
        val c = mozc.convert("きょう"); mozc.reading("漢字"); mozc.chosen(c[2]); assertEquals("picking still works after a reading", c[2].text, first("きょう"))
    }
}
