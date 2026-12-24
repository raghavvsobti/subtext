package app.subtext

/**
 * Names, places, brands and festivals. A word listed here is never corrected, and gets its capitals when it has only
 * one reading. Words with a second everyday meaning ("will", "rose", "asha") keep the case you typed, unless a surname follows.
 */
object Proper {
    private var one: Map<String, String> = emptyMap()
    private var phrases: Map<String, String> = emptyMap()
    private var maybe: Set<String> = emptySet()
    private var surnames: Set<String> = emptySet()
    /** Names learned from this user: contacts whose chats were read, and words they capitalise themselves. */
    @Volatile private var mine: Map<String, String> = emptyMap()
    @Volatile var ready = false

    /**
     * One entry a line. "word" takes a first capital, "Word Form" and "iPhone" are written as shown, "word^" is also a
     * surname, "~word" has a second meaning, "~word^" is a first name with a second meaning.
     */
    fun load(lines: Sequence<String>) {
        val a = HashMap<String, String>(40000); val p = HashMap<String, String>(2000)
        val m = HashSet<String>(3000); val s = HashSet<String>(3000)
        for (l in lines) {
            if (l.isEmpty()) continue
            val x = l.removeSuffix("^")
            when {
                l[0] == '~' -> m.add(x.substring(1) + if (x.length < l.length) "^" else "")
                ' ' in x -> p[x.lowercase()] = x
                x.any { it.isUpperCase() } -> a[x.lowercase()] = x
                else -> { a[x] = x.replaceFirstChar { it.uppercase() }; if (x.length < l.length) s.add(x) }
            }
        }
        one = a; phrases = p; maybe = m; surnames = s
        ready = true
    }

    fun setMine(names: Map<String, String>) { mine = HashMap(names) }

    /** Every word autocorrect must leave alone. */
    fun guarded(): Set<String> = HashSet<String>(one.size * 2).apply { addAll(one.keys); for (w in maybe) add(w.removeSuffix("^")) }

    fun isName(w: String): Boolean = mine.containsKey(w) || one.containsKey(w)

    /** The written form of one word, or null when it takes no capital. */
    fun form(low: String): String? = mine[low] ?: one[low] ?: AutoFix.proper[low]
        ?: if (low.endsWith("'s") && low.length > 4) (mine[low.dropLast(2)] ?: one[low.dropLast(2)])?.plus("'s") else null

    /** A first name with a second meaning counts as a name when a surname follows: "asha sharma". */
    fun nameBefore(low: String, next: String): String? =
        if (maybe.contains("$low^") && surnames.contains(next)) low.replaceFirstChar { it.uppercase() } else null

    /** True for a first name whose other meaning is rare enough that a contact called so settles it: "kiran", not "khushi". */
    fun contactName(low: String): Boolean = maybe.contains("$low^") && (Glide.entry(low)?.freq ?: 0f) < 4.7f

    /** The longest listed phrase that ends with the last of `words` (all lowercase), or null. */
    fun phrase(words: List<String>): String? {
        for (k in minOf(5, words.size) downTo 2) phrases[words.subList(words.size - k, words.size).joinToString(" ")]?.let { return it }
        return null
    }

    /** Puts capitals into a message whose words are already spelled right. Touches lowercase words only. */
    fun apply(text: String, skip: (String) -> Boolean = { false }): String {
        val ms = word.findAll(text).filter { m ->
            val s = m.range.first; val e = m.range.last + 1
            (s == 0 || text[s - 1].isWhitespace() || text[s - 1] in "(\"“‘[-") && (e == text.length || text[e].isWhitespace() || (text[e] in ".,!?;:)\"”’]…-" && !(text[e] == '.' && e + 1 < text.length && text[e + 1].isLetterOrDigit())))
        }.toList()
        if (ms.isEmpty()) return text
        val low = ms.map { it.value.lowercase() }
        val out = arrayOfNulls<String>(ms.size)
        for (i in ms.indices) {
            if (ms[i].value != low[i] || skip(low[i])) continue
            out[i] = form(low[i]) ?: if (i + 1 < ms.size && text[ms[i].range.last + 1] == ' ') nameBefore(low[i], low[i + 1]) else null
        }
        var run = 0
        for (i in ms.indices) {
            run = if (i > 0 && ms[i].range.first - ms[i - 1].range.last == 2 && text[ms[i].range.first - 1] == ' ') run + 1 else 1
            if (run < 2) continue
            val ph = phrase(low.subList(i - minOf(run, 5) + 1, i + 1)) ?: continue
            val parts = ph.split(' ')
            for ((k, w) in parts.withIndex()) { val j = i - parts.size + 1 + k; if (ms[j].value == low[j] && !skip(low[j])) out[j] = w }
        }
        val sb = StringBuilder(); var at = 0
        for ((i, m) in ms.withIndex()) { val r = out[i] ?: continue; sb.append(text, at, m.range.first).append(r); at = m.range.last + 1 }
        return sb.append(text, at, text.length).toString()
    }

    private val word = Regex("[A-Za-z]+(?:'[A-Za-z]+)*")
}
