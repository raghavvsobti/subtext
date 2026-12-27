package app.subtext

enum class Who { ME, THEM, UNKNOWN }

data class TextNode(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int, val editable: Boolean)
data class Line(val who: Who, val text: String)
data class Parsed(val title: String, val lines: List<Line>) {
    val sided: Boolean get() = lines.any { it.who == Who.ME } && lines.any { it.who == Who.THEM }

    fun transcript(maxLines: Int = 30, maxChars: Int = 600): String {
        val sb = StringBuilder()
        for (l in lines.takeLast(maxLines)) {
            val tag = if (!sided) "MSG" else when (l.who) { Who.ME -> "ME"; Who.THEM -> "THEM"; Who.UNKNOWN -> "?" }
            sb.append(tag).append(": ").append(Otp.mask(l.text).replace('\n', ' ').let { if (it.length > maxChars) it.take(maxChars) + "…" else it }).append('\n')
        }
        return sb.toString().trim()
    }
}

/** Turns the text nodes visible on a chat screen into an ordered transcript. Pure logic, no Android types. */
object ChatParse {
    private val time = Regex("""^\(?\d{1,2}[:.]\d{2}(\s?[AaPp]\.?[Mm]\.?)?\)?$""")
    private val noise = setOf(
        "delivered", "seen", "read", "sent", "today", "yesterday", "online", "typing…", "typing...",
        "message", "type a message", "send", "reply", "edited", "new messages", "unread messages", "gif", "active now"
    )

    fun isNoise(t: String): Boolean {
        val s = t.trim()
        if (s.isEmpty()) return true
        if (time.matches(s)) return true
        return noise.contains(s.lowercase())
    }

    /** Joins an older screen onto the messages already collected, dropping the lines both screens share. */
    fun merge(older: List<Line>, acc: List<Line>): List<Line> {
        for (k in minOf(older.size, acc.size) downTo 1) {
            if (older.takeLast(k) == acc.take(k)) return older + acc.drop(k)
        }
        return older + acc
    }

    /** Plain text of a chat, ready to paste into another app. */
    fun export(p: Parsed, appName: String, intro: String): String {
        val them = p.title.ifBlank { "Them" }
        val sb = StringBuilder()
        if (intro.isNotBlank()) sb.append(intro.trim()).append("\n\n")
        sb.append("Chat").append(if (p.title.isNotBlank()) " with " + p.title else "")
            .append(if (appName.isNotBlank()) " on $appName" else "")
            .append(", last ").append(p.lines.size).append(" messages, oldest first:\n\n")
        for (l in p.lines) {
            val who = if (!p.sided) "-" else when (l.who) { Who.ME -> "Me:"; Who.THEM -> "$them:"; Who.UNKNOWN -> "?:" }
            sb.append(who).append(' ').append(Otp.mask(l.text)).append('\n')
        }
        return sb.toString().trim()
    }

    fun parse(nodes: List<TextNode>, w: Int, h: Int, maxLines: Int = 30, maxChars: Int = 4000): Parsed {
        if (w <= 0 || h <= 0) return Parsed("", emptyList())
        val headerEnd = (h * 0.13).toInt()
        // The message box is the lowest editable node. Messages sit above it.
        val inputTop = nodes.filter { it.editable && it.top > h / 3 }.minOfOrNull { it.top } ?: h

        val title = nodes
            .filter { !it.editable && it.bottom <= headerEnd + (h * 0.03).toInt() && !isNoise(it.text) && it.text.trim().length in 1..40 }
            .sortedWith(compareBy({ it.top }, { it.left }))
            .firstOrNull()?.text?.trim() ?: ""

        val body = nodes
            .filter { !it.editable && it.top >= headerEnd && it.bottom <= inputTop && it.right > it.left && !isNoise(it.text) }
            .sortedWith(compareBy({ it.top }, { it.left }))

        val out = ArrayList<Line>()
        for (n in body) {
            val l = n.left
            val r = w - n.right
            val width = n.right - n.left
            val centered = Math.abs(l - r) < w * 0.06
            val who = when {
                centered && width < w * 0.6 -> continue // date chips, system notes
                centered -> Who.UNKNOWN
                l < r -> Who.THEM
                else -> Who.ME
            }
            var text = n.text.trim()
            if (text.length > 600) text = text.substring(0, 600) + "…"
            val last = out.lastOrNull()
            if (last != null && last.who == who && last.text == text) continue
            out.add(Line(who, text))
        }
        var kept: List<Line> = out.takeLast(maxLines)
        while (kept.size > 4 && kept.sumOf { it.text.length } > maxChars) kept = kept.drop(1)
        return Parsed(title, kept)
    }

    /** Reads a pasted or transcribed chat: lines starting with ME: / THEM: and an optional TITLE: line. */
    fun fromText(raw: String): Parsed {
        var title = ""
        val lines = ArrayList<Line>()
        for (row in raw.lines()) {
            val s = row.trim()
            if (s.isEmpty()) continue
            val up = s.uppercase()
            when {
                up.startsWith("TITLE:") -> title = s.substring(6).trim()
                up.startsWith("ME:") -> lines.add(Line(Who.ME, s.substring(3).trim()))
                up.startsWith("THEM:") -> lines.add(Line(Who.THEM, s.substring(5).trim()))
                else -> lines.add(Line(Who.UNKNOWN, s))
            }
        }
        return Parsed(title, lines.filter { it.text.isNotEmpty() }.takeLast(40))
    }

    private val blockWords = listOf(
        "bank", "wallet", "finance", "authenticator", "password", "keepass", "bitwarden", "1password", "lastpass",
        "dashlane", "crypto", "binance", "coinbase", "revolut", "paypal", "gpay", "paisa", "venmo", "cashapp", "squareup.cash",
        "payments", "trading", "broker", "otp", "authy",
        // Money apps without any of those words in their package name
        "com.axis.", "com.sbi.", "hdfc", "icici", "kotak", "paytm", "phonepe", "npci", "bhim", "dreamplug", "mobikwik", "freecharge",
        "zerodha", "groww", "upstox", "angelbroking", "razorpay", "emiratesnbd", "enbd", "adcb", "mashreq", "transferwise", "monzo", "klarna"
    )

    fun blocked(pkg: String?): Boolean {
        val p = (pkg ?: "").lowercase()
        return blockWords.any { p.contains(it) }
    }
}
