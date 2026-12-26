package local.clikeyboard

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.math.BigDecimal

/** The cases in answers/, which come from CLI Launcher and every app has to pass. */
@RunWith(RobolectricTestRunner::class)
class AnswersTest {
    private fun all(name: String) = JSONArray(File("../answers/$name.json").readText()).let { a -> assertTrue(a.length() > 5); List(a.length()) { a.getJSONObject(it) } }
    private fun JSONObject.text(k: String) = if (isNull(k)) null else getString(k)
    private fun check(name: String, f: (String) -> String?) = all(name).forEach { assertEquals(it.getString("ask"), it.text("answer"), f(it.getString("ask"))) }
    private fun plain(n: Any) = BigDecimal("$n").stripTrailingZeros().toPlainString()

    @Test fun sums() = check("sums", Calc::eval)
    @Test fun units() = check("units", Units::convert)
    @Test fun weights() = check("weights") { Plate.weigh(it) ?: Sections.weigh(it) }
    @Test fun threads() = check("threads") { q -> q.substringAfter(' ').let { if (q.startsWith("tap ")) Bolts.tap(it) else Bolts.bolt(it) } }
    @Test fun sizesInText() = all("sizes").forEach { c -> assertEquals(c.getString("ask"), c.getJSONArray("answer").let { a -> List(a.length()) { a.getString(it) } }, Units.common(c.getString("ask"))) }

    @Test fun typed() {
        assertEquals("242.4 kg (310UB40.4, 40.4 kg/m)", Commands.units("310ub40.4 6m")); assertEquals("242.4 kg (310UB40.4, 40.4 kg/m)", Commands.run("Weight 310UB40.4 6m"))
        assertEquals("135.65 kg (steel, 7850 kg/m3)", Commands.units("weight 2400x1200x6")); assertEquals("M12 x 1.75: 10.2 mm drill", Commands.run("Tap M12")); assertEquals("1/2-13 UNC: 10.8 mm drill", Commands.units("Tap 1/2 UNC")); assertEquals("#10-32 UNF: 4.1 mm drill", Commands.run("tap #10-32"))
        for (q in listOf("tap", "tap m13", "bolt", "weight", "310ub40.4 cheese", "310ub40.4 6m 3m", "a 3/4\" bolt")) assertEquals(q, null, Commands.units(q))
        assertTrue(Commands.isHint(Commands.units("310ub")!!)); assertTrue(Commands.isHint(Commands.units("300ub40")!!)); assertTrue(!Commands.isHint(Commands.units("bolt m12")!!))
        assertEquals("3.6576 m", Commands.units("12 ft in m"))
    }

    @Test fun everySection() = all("sections").forEach { val n = it.getString("name"); assertEquals("${plain(it.get("kg"))} kg/m ($n)", Sections.weigh(n)) }

    @Test fun everyBolt() = all("bolts").forEach { b ->
        val m = b.getString("size"); fun mm(k: String) = "${plain(b.get(k))} mm"
        assertEquals("$m x ${plain(b.get("pitch"))}: ${mm("drill")} drill", Bolts.tap(m))
        b.getJSONObject("fine").let { f -> f.keys().forEach { assertEquals("$m x $it: ${plain(f.get(it))} mm drill", Bolts.tap("${m}x$it")) } }
        val other = listOf("older", "structural").filter { b.has("$it spanner") }.joinToString(", ") { "$it ${mm("$it spanner")}" }
        assertEquals("$m: ${mm("spanner")} spanner" + (if (other.isEmpty()) "" else " ($other)") + ", ${mm("hole")} hole" + (if (b.has("structural hole") && mm("structural hole") != mm("hole")) " (structural ${mm("structural hole")})" else ""), Bolts.bolt(m))
    }

    @Test fun everyInchThread() = all("inch").forEach { b ->
        val s = b.getString("size"); val both = listOf("unc", "unf").map { "$s-${b.get(it)} ${it.uppercase()}: ${plain(b.get("$it drill"))} mm drill" }
        assertEquals(both[0], Bolts.tap("$s unc")); assertEquals(both[1], Bolts.tap("$s-${b.get("unf")}")); assertEquals(both.joinToString(", "), Bolts.tap(s + if ('#' in s || '/' in s) "" else " in"))
        val bolt = Bolts.bolt("$s unc")
        if (!b.has("spanner")) assertEquals(null, bolt)
        else assertTrue("$bolt", bolt!!.startsWith("$s in: ${b.getString("spanner")} in spanner" + (if (b.has("structural spanner")) " (structural ${b.getString("structural spanner")} in)" else "") + ", ${b.getString("hole")} in hole ("))
    }
}
