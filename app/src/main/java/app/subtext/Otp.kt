package app.subtext

/**
 * One-time codes found in SMS and notifications. Held in memory only, never saved,
 * never sent to an AI, and forgotten after 10 minutes or once used.
 */
object Otp {
    class Code(val code: String, val from: String, val at: Long)

    const val TTL = 10 * 60 * 1000L

    @Volatile var latest: Code? = null
    private val used = HashSet<String>()
    @Volatile var onNew: (() -> Unit)? = null

    private val keyword = Regex(
        "(?i)(\\botp\\b|one[- ]?time|verif|passcode|pass code|security code|login code|sign[- ]?in|auth|\\bcode\\b|\\bpin\\b|password|\\btan\\b|رمز|كود|ओटीपी|कोड|सत्यापन)"
    )
    private val number = Regex("(?<![\\d/:])(?<!\\d[.,])(?:[A-Za-z]-)?(\\d{3}[- ]\\d{3}|\\d{4,8})(?![\\d/:]|[.,]\\d)")
    private val moneyBefore = Regex("(?i)(aed|inr|rs\\.?|₹|\\$|usd|dhs|sar|[x*]+|a/c|no\\.?|ending|ends with)\\s?$")

    /** The code in a message, and the exact text it appears as. Null when the message holds no code. */
    fun findRaw(text: String): Pair<String, String>? {
        if (text.isBlank() || !keyword.containsMatchIn(text)) return null
        val kws = keyword.findAll(text).map { it.range.first }.toList()
        var best: Pair<String, String>? = null
        var bestScore = Double.NEGATIVE_INFINITY
        for (m in number.findAll(text)) {
            val raw = m.groupValues[1]
            val code = raw.filter { it.isDigit() }
            if (code.length !in 4..8) continue
            val start = m.groups[1]!!.range.first
            if (moneyBefore.containsMatchIn(text.substring(maxOf(0, start - 10), start))) continue
            var score = -(kws.minOf { Math.abs(it - start) }).toDouble()
            if (code.length == 6) score += 30
            if (code.length == 4 && (code.startsWith("19") || code.startsWith("20"))) score -= 60
            if (score > bestScore) { bestScore = score; best = code to raw }
        }
        return best
    }

    fun find(text: String): String? = findRaw(text)?.first

    /** Hides any code in text that leaves the phone, e.g. a chat sent to the AI. */
    fun mask(text: String): String {
        val r = findRaw(text) ?: return text
        return text.replace(r.second, "•".repeat(r.second.length))
    }

    fun post(code: String, from: String, at: Long) {
        synchronized(used) { if (used.contains(code)) return }
        val cur = latest
        if (cur != null && cur.at > at) return
        if (System.currentTimeMillis() - at > TTL) return
        if (cur != null && cur.code == code) return
        latest = Code(code, from, at)
        onNew?.invoke()
    }

    fun fresh(now: Long = System.currentTimeMillis()): Code? =
        latest?.takeIf { now - it.at < TTL && synchronized(used) { !used.contains(it.code) } }

    fun markUsed(code: String) {
        synchronized(used) { used.add(code) }
        if (latest?.code == code) latest = null
    }
}
