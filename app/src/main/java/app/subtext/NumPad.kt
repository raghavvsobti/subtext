package app.subtext

import android.text.InputType

/** The dial pad shown in number, phone and date boxes. Pure layout, so it is covered by unit tests. */
object NumPad {
    enum class Type { PHONE, DATE, DECIMAL, PLAIN }

    const val BACK = "⌫"
    const val ENTER = "⏎"
    const val SPACE = "␣"

    /** Which pad a text box needs, or null when it wants letters. */
    fun typeFor(inputType: Int): Type? = when (inputType and InputType.TYPE_MASK_CLASS) {
        InputType.TYPE_CLASS_PHONE -> Type.PHONE
        InputType.TYPE_CLASS_DATETIME -> Type.DATE
        InputType.TYPE_CLASS_NUMBER ->
            if ((inputType and (InputType.TYPE_NUMBER_FLAG_DECIMAL or InputType.TYPE_NUMBER_FLAG_SIGNED)) != 0) Type.DECIMAL else Type.PLAIN
        else -> null
    }

    fun layout(t: Type): List<List<String>> = when (t) {
        Type.PLAIN -> listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf(BACK, "0", ENTER))
        Type.PHONE -> pad("+", "-", "*", "#")
        Type.DATE -> pad("/", ":", "-", SPACE)
        Type.DECIMAL -> pad("-", ",", "00", ".")
    }

    private val phoneIn = Regex("(?<![\\w+])\\+?\\d[\\d ()\\-.]{5,18}\\d(?!\\w)")
    private val money = Regex("(?i)^(?:aed|inr|usd|eur|gbp|sar|dhs?\\.?|rs\\.?|[₹$€£])?\\s*(-?\\d[\\d,]*(?:\\.\\d+)?)\\s*(?:aed|inr|usd|eur|gbp|sar|dhs?\\.?|rs\\.?|[₹$€£])?$")
    private val grouped = Regex("-?\\d{1,3}(,\\d{2,3})*,\\d{3}(\\.\\d+)?")

    /**
     * What copied text becomes in this kind of box, or null when it does not fit.
     * It never drops a decimal point or guesses, so an amount cannot change size on the way in.
     */
    fun fit(t: Type, copied: String): String? {
        val s = copied.trim()
        if (s.isEmpty() || s.length > 1000 || s.none { it.isDigit() }) return null
        return when (t) {
            Type.PLAIN -> {
                val joined = s.filter { it != ' ' && it != '-' && it != '\u00A0' }
                when {
                    s[0].isDigit() && joined.length <= 34 && joined.all { it in '0'..'9' } -> joined
                    grouped.matches(s) && !s.contains('.') && s[0] != '-' -> s.replace(",", "")
                    else -> Otp.find(s)
                }
            }
            Type.DECIMAL -> money.find(s)?.groupValues?.get(1)?.let { n ->
                if (!n.contains(',')) n else if (grouped.matches(n)) n.replace(",", "") else null
            }
            Type.PHONE -> {
                val all = s.filter { it !in " ()-.\u00A0" }
                if (all.length in 3..20 && all.withIndex().all { (i, c) -> c in '0'..'9' || c == '*' || c == '#' || (c == '+' && i == 0) }) all
                else phoneIn.findAll(s).map { m -> m.value.filter { it in '0'..'9' || it == '+' } }.filter { it.length in 7..16 }.distinct().toList().singleOrNull()
            }
            Type.DATE -> s.takeIf { it.length <= 25 && it.all { c -> c in '0'..'9' || c in "/:-. " } }
        }
    }

    private fun pad(side1: String, side2: String, left: String, right: String) = listOf(
        listOf("1", "2", "3", BACK), listOf("4", "5", "6", side1), listOf("7", "8", "9", side2), listOf(left, "0", right, ENTER)
    )

    /** The letters printed under the digits on a phone dialer. */
    val dialLetters = mapOf("2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL", "6" to "MNO", "7" to "PQRS", "8" to "TUV", "9" to "WXYZ", "0" to "+")

    /** What a hold types: + on 0, pause and wait on * and #, as in the dialer. */
    val phoneHold = mapOf("0" to listOf("+"), "*" to listOf(","), "#" to listOf(";"), "-" to listOf(" ", "(", ")"))
}
