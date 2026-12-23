package app.subtext

/** Keyboard color theme. */
class Skin(
    val id: String, val name: String, val light: Boolean,
    val bg: Int, val bg2: Int, val key: Int, val keyAlt: Int, val down: Int,
    val pop: Int, val text: Int, val dim: Int, val card: Int, val shadow: Int,
    /** Capital letters on the keycaps at all times. */
    val upper: Boolean = false,
    val radius: Float = 7f,
    /** Enter key filled with the mode color. Off: same gray as the other keys. */
    val accentEnter: Boolean = true,
    /** Color of the shift arrow when shift is on. 0: highlight the key instead. */
    val activeTint: Int = 0,
    /** Text on the space bar. Empty: "Subtext". */
    val spaceText: String = ""
) {
    companion object {
        val all = listOf(
            Skin("midnight", "Midnight", false, 0xFF12141A.toInt(), 0xFF181B23.toInt(), 0xFF2B2F3A.toInt(), 0xFF1D2028.toInt(),
                0xFF4B5162.toInt(), 0xFF3B404E.toInt(), 0xFFFFFFFF.toInt(), 0xFF9299A6.toInt(), 0xFF21252E.toInt(), 0x59000000),
            Skin("onyx", "Onyx", false, 0xFF000000.toInt(), 0xFF060607.toInt(), 0xFF1B1C21.toInt(), 0xFF0F1013.toInt(),
                0xFF3B3D46.toInt(), 0xFF2B2D35.toInt(), 0xFFFFFFFF.toInt(), 0xFF8A8F99.toInt(), 0xFF15161A.toInt(), 0x00000000),
            Skin("aurora", "Aurora", false, 0xFF15122E.toInt(), 0xFF24123D.toInt(), 0xFF302C50.toInt(), 0xFF201C3C.toInt(),
                0xFF504A78.toInt(), 0xFF3D3864.toInt(), 0xFFFFFFFF.toInt(), 0xFFA9A4C8.toInt(), 0xFF272347.toInt(), 0x59000000),
            Skin("samsung", "Samsung", false, 0xFF0D0D0D.toInt(), 0xFF0D0D0D.toInt(), 0xFF2B2B2B.toInt(), 0xFF2B2B2B.toInt(),
                0xFF4A4A4A.toInt(), 0xFF3A3A3A.toInt(), 0xFFF2F2F2.toInt(), 0xFFA0A0A0.toInt(), 0xFF1E1E1E.toInt(), 0x00000000,
                radius = 11f, accentEnter = false, activeTint = 0xFF4C8DFF.toInt(), spaceText = "English (US)"),
            Skin("pearl", "Pearl", true, 0xFFECEEF3.toInt(), 0xFFDFE3EA.toInt(), 0xFFFFFFFF.toInt(), 0xFFC6CCD7.toInt(),
                0xFFB0B7C4.toInt(), 0xFFFFFFFF.toInt(), 0xFF14161A.toInt(), 0xFF626A78.toInt(), 0xFFFFFFFF.toInt(), 0x33000000)
        )
        fun of(id: String?): Skin = all.firstOrNull { it.id == id } ?: all[0]
    }
}
