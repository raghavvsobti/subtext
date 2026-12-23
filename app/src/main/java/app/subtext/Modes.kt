package app.subtext

enum class Mode(val id: String, val label: String, val color: Int, val brief: String, val angles: String) {
    AUTO("auto", "Auto", 0xFFE8EAED.toInt(),
        "Pick the mode yourself from: rizz, sincere, friend, work, family, peace, closer, revive, roast. Judge by the app and the tone, follow that mode, and report it.",
        "three angles fitting the mode you picked"),
    RIZZ("rizz", "Rizz", 0xFFFF5C8A.toInt(),
        "Flirting. Confident and playful, built on a detail they gave. Tease lightly, show real interest, and move things forward when the vibe supports it. No recycled pickup lines, no empty compliments, no interview questions.",
        "playful tease / genuine interest / bold move"),
    SINCERE("sincere", "Sincere", 0xFFF0ABFC.toInt(),
        "Sincere, decent and smart. Warm and genuine without being cheesy. Articulate and thoughtful: respond to what they actually said, show real curiosity, and add one sharp insight or a light witty touch. Respectful and confident, never needy. No flattery, no pickup lines, little slang, clean grammar.",
        "genuine and warm / thoughtful insight / gracious with a light touch"),
    FRIEND("friend", "Friend", 0xFF2DD4BF.toInt(),
        "Chat with a friend. Banter, support, plans. Relaxed and natural.",
        "joke / real talk / make a plan"),
    WORK("work", "Work", 0xFF60A5FA.toInt(),
        "Professional chat. Answer first, then the next step. Polite, short, no slang, no fluff.",
        "direct answer / diplomatic / brief with next step"),
    FAMILY("family", "Family", 0xFFFBBF24.toInt(),
        "Family chat. Warm, patient, simple words. Reassure where needed.",
        "warm / reassuring / practical"),
    PEACE("peace", "Peace", 0xFF4ADE80.toInt(),
        "Tense moment. Lower the temperature. Name their feeling, own the user's part where fair, no blame, no sarcasm, no 'but'.",
        "validate their feeling / take ownership / suggest a reset"),
    CLOSER("closer", "Closer", 0xFFA78BFA.toInt(),
        "Negotiation or sales. Friendly and firm. One clear ask per message. Never lie or invent numbers.",
        "calibrated question / restate value / propose next step"),
    REVIVE("revive", "Revive", 0xFFFB923C.toInt(),
        "The chat went quiet. Restart it with zero pressure and zero guilt about the silence.",
        "callback to an old topic / fresh hook / easy question"),
    ROAST("roast", "Roast", 0xFFF87171.toInt(),
        "Playful comebacks. Quick and witty. Aim at the situation or their words, never at looks, identity, family or insecurities.",
        "witty / deadpan / self-aware"),
    CUSTOM("custom", "Custom", 0xFF22D3EE.toInt(), "", "three different takes");

    companion object {
        fun of(id: String?): Mode = entries.firstOrNull { it.id == id } ?: AUTO

        fun hintFor(pkg: String?): String {
            val p = (pkg ?: "").lowercase()
            return when {
                listOf("tinder", "bumble", "hinge", "badoo", "okcupid", "happn", "grindr", "feeld").any { p.contains(it) } -> "This is a dating app. Rizz is the likely mode."
                listOf("slack", "teams", "linkedin", "gm", "outlook", "email", "mail").any { p.contains(it) } -> "This is a work or email app. Work is the likely mode."
                else -> "This is a general messaging app. Judge from the tone."
            }
        }
    }
}
