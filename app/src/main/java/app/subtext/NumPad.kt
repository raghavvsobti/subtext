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

    private fun pad(side1: String, side2: String, left: String, right: String) = listOf(
        listOf("1", "2", "3", BACK), listOf("4", "5", "6", side1), listOf("7", "8", "9", side2), listOf(left, "0", right, ENTER)
    )

    /** The letters printed under the digits on a phone dialer. */
    val dialLetters = mapOf("2" to "ABC", "3" to "DEF", "4" to "GHI", "5" to "JKL", "6" to "MNO", "7" to "PQRS", "8" to "TUV", "9" to "WXYZ", "0" to "+")

    /** What a hold types: + on 0, pause and wait on * and #, as in the dialer. */
    val phoneHold = mapOf("0" to listOf("+"), "*" to listOf(","), "#" to listOf(";"), "-" to listOf(" ", "(", ")"))
}
