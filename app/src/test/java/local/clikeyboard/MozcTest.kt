package local.clikeyboard

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** The messages to and from Mozc. The engine itself is tested by EngineTest, and on a virtual phone. */
class MozcTest {
    private val asked = ArrayList<ByteArray>()
    private fun word(id: Int, key: String, value: String) = Msg().put(1, id).put(2, 0).put(3, key).put(4, value)
    private val mozc = Mozc { b ->
        val input = Msg.bytes(b, 1)!!; asked += input
        val out = Msg().put(1, 77L).put(3, true)
        if (Msg.number(input, 1) == 3L) out.put(14, Msg().put(1, 0).put(2, word(0, "きょうは", "今日は")).put(2, word(-3, "きょう", "京")).put(2, word(5, "きょうはいい", "今日はいい")))
        Msg().put(1, input).put(2, out).bytes()
    }

    @Test fun numbersAndText() {
        // From the protobuf guide: field 1 = 150, field 2 = "testing".
        assertArrayEquals(byteArrayOf(8, 0x96.toByte(), 1, 0x12, 7) + "testing".toByteArray(), Msg().put(1, 150).put(2, "testing").bytes())
        assertEquals(-3, Msg.number(Msg().put(4, -3).bytes(), 4)!!.toInt())
        assertEquals(null, Msg.bytes(Msg().put(4, 9).bytes(), 4))
    }
    @Test fun choices() {
        val got = mozc.convert("きょうは")
        assertEquals(listOf("今日は", "京", "今日はいい"), got.map { it.text })
        assertEquals("京 covers only the first 3 kana", listOf(4, 3, 4), got.map { it.used })
        assertEquals(listOf(1L, 17L, 6L, 7L, 5L, 3L), asked.map { Msg.number(it, 1) })
        assertEquals("the session number is sent", 77L, Msg.number(asked.last(), 2))
        assertEquals("きょうは", Msg.bytes(Msg.bytes(asked.last(), 3)!!, 5)!!.decodeToString())
    }
    @Test fun picking() {
        val got = mozc.convert("きょうは"); asked.clear()
        mozc.chosen(got[1])
        val c = Msg.bytes(asked[0], 4)!!
        assertEquals(7L, Msg.number(c, 1)); assertEquals(-3, Msg.number(c, 2)!!.toInt())
        asked.clear(); mozc.chosen(Cand("2026年", "きょうは")); assertEquals("a date is not Mozc's, so it isn't told", 0, asked.size)
    }
    @Test fun readsKanji() {
        // The pieces of the text are groups, which start and end with a mark: field 2 as type 3, then type 4.
        fun piece(key: String, value: String) = byteArrayOf(0x13) + Msg().put(3, 1).put(4, value).put(5, 2).put(6, key).bytes() + byteArrayOf(0x14)
        val m = Mozc { b -> asked += Msg.bytes(b, 1)!!; Msg().put(2, Msg().put(1, 77L).put(5, Msg().put(1, 0).bytes() + piece("きょうは", "今日は") + piece("てんき", "天気"))).bytes() }
        assertEquals(listOf("きょうは", "てんき"), m.reading("今日は天気"))
        val c = asked.map { Msg.bytes(it, 4) }.first { it != null && Msg.number(it, 1) == 8L }!!
        assertEquals("今日は天気", Msg.bytes(c, 4)!!.decodeToString())
        assertEquals(null, Mozc { ByteArray(0) }.reading("今日"))
    }
    @Test fun nothingBack() { assertEquals(0, Mozc { ByteArray(0) }.convert("あ").size) }
}
