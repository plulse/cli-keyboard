package local.clikeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The readings are what the real engine answers. */
class FuriganaTest {
    private fun show(text: String, vararg known: Pair<String, String>) = Furigana.read(text) { known.toMap()[it]?.split("|") }.joinToString("") { if (it.reading == null) it.text else "${it.text}[${it.reading}]" }

    @Test fun sharesTheReadingOut() {
        assertEquals("今日[きょう]", show("今日", "今日" to "きょう"))
        assertEquals("取[と]り扱[あつか]い説明書[せつめいしょ]", show("取り扱い説明書", "取り扱い説明書" to "とりあつかいせつめいしょ"))
        assertEquals("母[はは]は元気[げんき]", show("母は元気", "母は元気" to "ははは|げんき"))
        assertEquals("一ヶ月[いっかげつ]", show("一ヶ月", "一ヶ月" to "いっかげつ"))
        assertEquals("三ヵ所[さんかしょ]", show("三ヵ所", "三ヵ所" to "さんか|しょ"))
        assertEquals("人々[ひとびと]", show("人々", "人々" to "ひとびと"))
    }
    @Test fun keepsTheRestAsWritten() {
        assertEquals("ギター弾[ひ]き", show("ギター弾き", "ギター弾き" to "ぎたーひき"))
        assertEquals("ＡＢＣ株式会社[かぶしきがいしゃ]", show("ＡＢＣ株式会社", "ＡＢＣ株式会社" to "ABCかぶしきがいしゃ"))
        assertEquals("寸法[すんぽう]は100×50mmです", show("寸法は100×50mmです", "寸法は100×50mmです" to "すんぽうは100×50mmです"))
        assertEquals("笑顔[えがお]😀です", show("笑顔😀です", "笑顔😀です" to "えがお😀です"))
        assertEquals("2人[にん]で３つ", show("2人で３つ", "2人で３つ" to "2にんで3つ"))
    }
    @Test fun numbersAndForeignWordsThatWereRead() {
        assertEquals("1日[ついたち]に2回[2かい]", show("1日に2回", "1日に2回" to "ついたちに2かい"))
        assertEquals("iPhoneを買[か]う", show("iPhoneを買う", "iPhoneを買う" to "あいふぉんをかう", "を買う" to "をかう"))
        assertEquals("50%引[ひ]き", show("50%引き", "50%引き" to "50ぱーせんとびき", "引き" to "ひき"))
    }
    @Test fun daysOfTheMonth() {
        assertEquals("12月[がつ]26日[26にち]に", show("12月26日に", "12月" to "12|がつ", "に" to "に")); assertEquals("20日[はつか]", show("20日"))
    }
    @Test fun oneSentenceAtATime() {
        val asked = ArrayList<String>(); val text = "名前は無い。\nabc\n" + "漢".repeat(300)
        assertEquals(text, Furigana.plain(Furigana.read(text) { asked += it; null })); assertEquals("名前は無い。", asked[0]); assertTrue(asked.all { it.length <= 80 && '\n' !in it }); assertTrue("abc" !in asked)
    }
    @Test fun isQuick() {
        val s = "吾輩は猫であるは".repeat(7); val r = "わがはいはねこであるは".repeat(7); val t = System.nanoTime(); assertEquals(56, s.length)
        val got = show(s, s to r); assertTrue(got, got.startsWith("吾輩[わがはい]は猫[ねこ]であるは")); val ms = (System.nanoTime() - t) / 1000000; assertTrue("$ms ms", ms < 1500)
    }
    @Test fun knowsKanji() { assertTrue(Furigana.has("abc漢")); assertTrue(Furigana.has("〆切")); assertTrue(!Furigana.has("ひらがなカタカナー、。abc 12")) }
}
