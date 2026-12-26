package local.clikeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class KanaTest {
    @Test fun repeatedTaps() { assertEquals('い', Kana.again('あ', 'あ')); assertEquals('あ', Kana.again('あ', 'ぉ')); assertEquals('ん', Kana.again('わ', 'を')) }
    @Test fun turns() { assertEquals("っづつ", listOf('つ', 'っ', 'づ').map(Kana::turn).joinToString("")); assertEquals("ばぱは", listOf('は', 'ば', 'ぱ').map(Kana::turn).joinToString("")); assertEquals('ん', Kana.turn('ん')) }
    @Test fun plain() = assertEquals("かつこう きよう はん つ ねこ", Kana.plain("がっこう きょう ぱん づ ねこ"))
    @Test fun widths() { assertEquals("ガッコウ", Kana.katakana("がっこう")); assertEquals("ｶﾞｯｺｳ", Kana.half("がっこう")); assertEquals("ﾊﾟﾝ", Kana.half("ぱん")); assertEquals("１２３ＡＢ", Kana.wide("123AB")); assertEquals("123", Kana.half("１２３")); assertEquals("ｶｰﾄﾞ｡", Kana.half("カード。")) }
    @Test fun dates() {
        val d = LocalDate.of(2026, 12, 25)
        assertEquals("12月25日", Kana.dates("きょう", d)[0]); assertTrue("2026/12/26" in Kana.dates("あした", d)); assertTrue("令和8年12月25日" in Kana.dates("きょう", d))
        assertEquals("午後3時5分", Kana.dates("いま", d, LocalTime.of(15, 5))[2])
    }
    @Test fun plainChoicesNeedNoEngine() = assertEquals(listOf("ねこ", "ネコ", "ﾈｺ"), Kana.candidates("ねこ", null).map { it.text })
    @Test fun numbersComeInBothWidths() = assertEquals(listOf("123", "１２３"), Kana.candidates("123", null).map { it.text })
}
