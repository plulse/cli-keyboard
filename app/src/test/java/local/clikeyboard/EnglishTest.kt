package local.clikeyboard

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class EnglishTest {
    companion object { private val en = English(File("src/main/assets/en.txt").inputStream(), File("src/main/assets/en2.txt").inputStream()) }
    private fun fix(w: String, prev: String? = null) = en.offer(w.map { Tap(it) }, prev).fix

    @Test fun fixesSlips() {
        val want = mapOf("teh" to "the", "keybord" to "keyboard", "recieve" to "receive", "tomorow" to "tomorrow", "definately" to "definitely", "thsi" to "this", "becuase" to "because",
            "wprk" to "work", "helko" to "hello", "seperate" to "separate", "goinf" to "going", "adn" to "and", "wierd" to "weird", "freind" to "friend", "yhe" to "the", "whst" to "what",
            "dont" to "don't", "im" to "I'm", "Teh" to "The", "sydney" to "Sydney", "i" to "I", "untill" to "until", "beleive" to "believe", "accomodation" to "accommodation", "tonihgt" to "tonight")
        val got = want.mapValues { fix(it.key) }
        assertEquals(want, got)
    }
    @Test fun usesAustralianSpelling() = assertEquals(listOf("colour", "organise", "centre", "favourite"), listOf("color", "organize", "center", "favorite").map { fix(it) })
    @Test fun leavesGoodWordsAlone() {
        for (w in "the quick brown fox jumps over a lazy dog form from its were there their well ill colour organise arvo lets NASA USB hello okay yeah gonna Sydney I'm don't quay ute".split(' ')) assertNull(w, fix(w))
    }
    @Test fun leavesOddThingsAlone() { for (w in listOf("abc123", "HTTP", "XKCD")) assertNull(w, fix(w)) }
    @Test fun splitsMissedSpaces() = assertEquals(listOf("of the", "in the", "I am", "thank you", "a lot"), listOf("ofthe", "inthe", "iam", "thankyou", "alot").map { fix(it) })
    @Test fun finishesWords() { assertEquals("keyboard", en.offer("keybo".map { Tap(it) }, null).rest); assertEquals("tomorrow", en.offer("tomor".map { Tap(it) }, null).rest) }
    @Test fun guessesNextWord() { assertTrue("you" in en.next("thank").take(2)); assertTrue(en.next("good").take(6).isNotEmpty()) }
    @Test fun touchPlaceMatters() {
        // A finger between o and p on the second letter means "work"; the same letters hit squarely could be anything.
        val taps = listOf(Tap('w'), Tap('p', Where.x('p') - .45f, Where.y('p')), Tap('r'), Tap('k'))
        assertEquals("work", en.offer(taps, null).fix)
    }
    @Test fun learns() {
        assertTrue(!en.knows("plulse")); en.learned(mapOf("plulse" to 3, "once" to 1), mapOf("hey plulse" to 4))
        assertTrue(en.knows("plulse")); assertNull(fix("plulse")); assertEquals("plulse", en.next("hey").first()); assertEquals("plulse", fix("plilse"))
        en.learned(emptyMap(), emptyMap())
    }
    @Test fun isQuick() {
        fix("accomodation"); val t = System.nanoTime(); repeat(50) { fix("accomodtion"); fix("keybp"); fix("internatinal") }
        val each = (System.nanoTime() - t) / 150e6; println("each fix: %.2f ms".format(each)); assertTrue("$each ms", each < 40)
    }
}
