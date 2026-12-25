package local.clikeyboard

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.util.Random

/** Types everyday sentences with shaky fingers, and counts how often the right word comes out. */
class AccuracyTest {
    private val text = """i will be there in about ten minutes can you grab some milk on the way home thanks for the help yesterday it was really good to see you
        we should probably leave early tomorrow because the traffic is terrible do you know what time the meeting starts i think the new keyboard is working well
        please send me the drawing when you get a chance the customer wants to change the colour of the bracket my flight lands at seven so dinner might be late
        have you finished reading that book yet let me know if you need anything else from the shop she said they were going to the beach this weekend
        the weather has been awful lately but it should improve by friday could you check whether the parts have arrived i am studying japanese every night before bed""".trim().split(Regex("\\s+"))

    @Test fun shakyFingers() {
        val en = English(File("src/main/assets/en.txt").inputStream(), File("src/main/assets/en2.txt").inputStream())
        val r = Random(7)
        for ((spread, need) in listOf(0f to .995f, .22f to .97f, .3f to .90f)) {
            var right = 0; var before = 0; var all = 0; val wrong = ArrayList<String>(); var prev: String? = null
            repeat(6) { for (w in text) {
                val taps = w.map { c ->
                    val x = Where.x(c) + r.nextGaussian().toFloat() * spread; val y = Where.y(c) + r.nextGaussian().toFloat() * spread * .9f
                    val hit = ('a'..'z').minBy { Where.far(x, y, it) }
                    Tap(hit, x, y)
                }
                val typed = taps.map { it.c }.joinToString("")
                val got = (en.offer(taps, prev).fix ?: typed).lowercase()
                all++; if (typed == w) before++
                if (got == w || got == "i'm" && w == "im") right++ else if (wrong.size < 14) wrong += "$w>$typed>$got"
                prev = w
            } }
            println("spread $spread: typed right %.1f%%, after fixing %.1f%%  %s".format(100f * before / all, 100f * right / all, wrong.joinToString(" ")))
            assertTrue("spread $spread gave ${right.toFloat() / all}", right.toFloat() / all >= need)
        }
    }
}
