package local.clikeyboard

import java.math.BigDecimal
import java.math.RoundingMode

// From CLI Launcher, so both apps give the same answers.

/** Plain logic with no Android in it, so it can be tested quickly. */
object Calc {
    private val allowed = Regex("[\\d\\s.+*/()-]*\\d[\\d\\s.+*/()-]*")
    /** Brackets inside brackets, so that a very long line can't use up the stack. */
    private const val DEEPEST = 200
    fun looksLikeSum(q: String) = allowed.matches(q)

    /** The answer as text, or null if the sum is not complete. */
    fun eval(q: String): String? = try {
        val t = Regex("\\d+\\.?\\d*|\\.\\d+|[-+*/()]").findAll(q).map { it.value }.toList()
        require(t.joinToString("") == q.replace(Regex("\\s"), ""))
        var i = 0; var depth = 0
        lateinit var sum: () -> Double
        fun atom(): Double {
            require(++depth <= DEEPEST)
            return when (val x = t[i++]) {
                "(" -> sum().also { require(t[i++] == ")") }
                "-" -> -atom()
                else -> x.toDouble()
            }.also { depth-- }
        }
        fun product(): Double {
            var v = atom()
            while (i < t.size && (t[i] == "*" || t[i] == "/")) v = if (t[i++] == "*") v * atom() else v / atom()
            return v
        }
        sum = {
            var v = product()
            while (i < t.size && (t[i] == "+" || t[i] == "-")) v = if (t[i++] == "+") v + product() else v - product()
            v
        }
        val v = sum()
        require(i == t.size && v.isFinite())
        BigDecimal(v).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    } catch (e: RuntimeException) { null }
}

/** Unit conversion, such as "25.4mm in" or "80 kg to lb". No Android in this file. */
object Units {
    private class U(val kind: String, val size: Double, val zero: Double = 0.0)
    private val all = mapOf(
        "mm" to U("length", .001), "cm" to U("length", .01), "m" to U("length", 1.0), "km" to U("length", 1000.0),
        "in" to U("length", .0254), "ft" to U("length", .3048), "yd" to U("length", .9144), "mi" to U("length", 1609.344),
        "g" to U("mass", .001), "kg" to U("mass", 1.0), "t" to U("mass", 1000.0), "lb" to U("mass", .45359237), "oz" to U("mass", .028349523125),
        "kpa" to U("pressure", 1e3), "mpa" to U("pressure", 1e6), "bar" to U("pressure", 1e5), "psi" to U("pressure", 6894.757293168),
        "n" to U("force", 1.0), "kn" to U("force", 1000.0), "lbf" to U("force", 4.4482216152605), "nm" to U("torque", 1.0), "ftlb" to U("torque", 1.3558179483314),
        "ml" to U("volume", .001), "l" to U("volume", 1.0), "gal" to U("volume", 3.785411784), "kmh" to U("speed", 1 / 3.6), "mph" to U("speed", .44704), "ms" to U("speed", 1.0),
        "c" to U("temperature", 1.0, 273.15), "f" to U("temperature", 5 / 9.0, 459.67 * 5 / 9),
    )
    private val same = mapOf("inch" to "in", "inches" to "in", "\"" to "in", "feet" to "ft", "foot" to "ft", "lbs" to "lb", "tonne" to "t", "tonnes" to "t", "litres" to "l", "kph" to "kmh", "km/h" to "kmh", "m/s" to "ms", "metres" to "m")
    private val shape = Regex("(-?\\d+(?:\\.\\d+)?|-?\\.\\d+)\\s*([a-z/\"]+)\\s+(?:(?:to|in)\\s+)?([a-z/\"]+)")

    /** The answer, or null if this is not a conversion. */
    fun convert(q: String): String? {
        val m = shape.matchEntire(q.trim().lowercase()) ?: return null
        val (n, a, b) = m.destructured
        val from = all[same[a] ?: a] ?: return null
        val to = all[same[b] ?: b] ?: return null
        if (from.kind != to.kind) return "$a and $b don't measure the same thing"
        val v = (n.toDouble() * from.size + from.zero - to.zero) / to.size
        // A number of several hundred digits is too long to work with.
        return if (v.isFinite()) tidy(v) + " " + (same[b] ?: b) else null
    }

    private val partner = mapOf("mm" to "in", "cm" to "in", "m" to "ft", "km" to "mi", "in" to "mm", "ft" to "m", "yd" to "m", "mi" to "km", "g" to "oz", "kg" to "lb", "t" to "lb", "lb" to "kg", "oz" to "g",
        "kpa" to "psi", "mpa" to "psi", "bar" to "psi", "psi" to "kpa", "n" to "lbf", "kn" to "lbf", "lbf" to "n", "nm" to "ftlb", "ftlb" to "nm", "ml" to "l", "l" to "gal", "gal" to "l", "kmh" to "mph", "mph" to "kmh", "ms" to "kmh", "c" to "f", "f" to "c")
    private val measure = Regex("(?<![\\d./])(-?\\d+(?:\\.\\d+)?)\\s*°?([a-z]+(?:/[a-z]+)?|\")(?![a-z\\d])")

    /** Every size in some text, with what it is in the other system: "25.4 mm = 1 in". */
    fun common(text: String): List<String> = measure.findAll(text.lowercase().replace(Regex("(?<=\\d),(?=\\d{3}(?!\\d))"), "")).mapNotNull { m ->
        val (n, u) = m.destructured; val from = same[u] ?: u
        partner[from]?.let { convert("$n $from $it") }?.let { "$n $from = $it" }
    }.distinct().take(5).toList()

    /** Five significant figures, but never fewer than the whole number. */
    fun tidy(v: Double): String {
        val d = BigDecimal(v)
        val whole = d.precision() - d.scale()
        return d.setScale((5 - whole).coerceIn(0, 8), RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()
    }
}

object Plate {
    private val metals = mapOf("steel" to 7850, "stainless" to 8000, "alu" to 2700, "aluminium" to 2700)
    private val shape = Regex("(\\d+(?:\\.\\d+)?)\\s*[x*]\\s*(\\d+(?:\\.\\d+)?)\\s*[x*]\\s*(\\d+(?:\\.\\d+)?)((?:\\s+\\S+)*)")

    /** "2400x1200x6", in millimetres, then a metal or a quantity if wanted. Null if it can't be read. */
    fun weigh(q: String): String? {
        val m = shape.matchEntire(q.trim().lowercase()) ?: return null
        var metal = "steel"; var count = 1
        for (w in m.groupValues[4].split(' ').filter { it.isNotEmpty() })
            if (w in metals) metal = w else count = w.removePrefix("x").toIntOrNull()?.takeIf { it > 0 } ?: return null
        val each = m.groupValues.subList(1, 4).fold(1.0) { a, s -> a * s.toDouble() } * 1e-9 * metals.getValue(metal)
        if (!(each * count).isFinite()) return null
        val one = "${Units.tidy(each)} kg" + if (count > 1) " each, ${Units.tidy(each * count)} kg for $count" else ""
        return "$one ($metal, ${metals[metal]} kg/m3)"
    }
}

