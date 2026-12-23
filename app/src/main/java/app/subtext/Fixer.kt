package app.subtext

/**
 * Decides what a word, or a whole message, should become. Pure logic with no Android parts,
 * so the exact code the keyboard runs is covered by unit tests.
 */
object Fixer {
    /** What the keyboard knows about the user. `count`: 2..99 means a word they use, 100 and up a spelling they chose to keep. */
    class Env(
        val count: (String) -> Int = { 0 },
        val sysValid: (String) -> Boolean = { false },
        val sysFix: (String) -> String? = { null },
        val hinglish: Boolean = true
    )

    class Plan(val fix: String?, val why: String)
    class Result(val text: String, val changes: List<String>, val kept: List<String>, val checked: Int)

    const val KEEP = 100

    /** The word right before the end of `head`, lowercase, if one sits there in the same sentence. */
    fun prevWord(head: String): String? {
        val t = head.trimEnd()
        if (t.isEmpty() || !t.last().isLetter() && t.last() != '\'') return null
        var j = t.length
        while (j > 0 && (t[j - 1].isLetter() || t[j - 1] == '\'')) j--
        return t.substring(j).lowercase().takeIf { it.isNotEmpty() }
    }

    private fun startsSentence(head: String): Boolean = head.trimEnd().let { it.isEmpty() || it.last() in ".!?\n" }

    /** What one finished word should become. `head` is the text before it. */
    fun plan(word: String, head: String, env: Env, taps: Glide.Taps?, ignoreKept: Boolean = false): Plan {
        if (word.isEmpty() || word.length > 24) return Plan(null, "")
        val low = word.lowercase()
        val count = env.count(low)
        if (count >= KEEP && !ignoreKept) return Plan(null, "on your keep list")
        var rep = AutoFix.fix(word)
        if (rep == null && word == low) rep = AutoFix.proper[low]
        // A capital letter mid-sentence is most likely a name. Leave it alone.
        val nameLike = word[0].isUpperCase() && !startsSentence(head)
        val known = Glide.known(low)
        // The phone's spell checker knows this word and Subtext does not: a name, a brand, a rare word. Keep it.
        val sysValid = !known && env.sysValid(low)
        val own = count in 2 until KEEP
        val odd = word.contains('\'') || word.drop(1).any { it.isUpperCase() }
        var why = ""
        if (rep == null) {
            why = when {
                !Glide.ready -> "the dictionary is still loading"
                nameLike -> "capital letter mid-sentence, treated as a name"
                own -> "a word you use often"
                sysValid -> "your phone's spell checker knows this word"
                odd -> "has an apostrophe or capitals inside"
                known -> "a real word"
                else -> "no close match found"
            }
            if (!nameLike && !own && !sysValid && !odd) {
                rep = Glide.correct(word, { env.count(it) in 2 until KEEP }, prevWord(head), taps)
                // Nothing found: use the spell checker's fix when it is a common word a small slip away.
                if (rep == null && !known && !env.hinglish) {
                    val s2 = env.sysFix(low)
                    if (s2 != null && !s2.contains(' ') && Glide.freqOf(s2) >= 3.6f && Math.abs(s2.length - low.length) <= 2) rep = s2
                }
                if (rep != null && word[0].isUpperCase()) rep = rep.replaceFirstChar { it.uppercase() }
                if (rep != null && (rep.startsWith("i ") || rep == "i")) rep = "I" + rep.substring(1)
            }
        }
        return Plan(rep?.takeIf { it != word }, why)
    }

    /** Autocorrects a whole message. Links, handles, numbers and names stay as they are. */
    fun text(body: String, env: Env): Result {
        val ms = Regex("[A-Za-z']+").findAll(body).toList()
        val rep = arrayOfNulls<String>(ms.size)
        val can = BooleanArray(ms.size)
        val kept = ArrayList<String>()
        for ((k, m) in ms.withIndex()) {
            val s = m.range.first
            val e = m.range.last + 1
            var a = s; while (a > 0 && !body[a - 1].isWhitespace()) a--
            var b = e; while (b < body.length && !body[b].isWhitespace()) b++
            val tok = body.substring(a, b).trimEnd('.', ',', '!', '?', ';', ':', ')', '"', '…')
            can[k] = (s == 0 || body[s - 1].isWhitespace() || body[s - 1] in "(\"“‘[") &&
                (e == body.length || body[e].isWhitespace() || body[e] in ".,!?;:)\"”’]…") &&
                !tok.contains("://") && !tok.contains('@') && !tok.contains('#') && !tok.contains('.') && !tok.contains('/') && tok.none { it.isDigit() }
            if (!can[k]) continue
            val head = body.substring(0, s)
            rep[k] = plan(m.value, head, env, null).fix
            if (rep[k] == null && env.count(m.value.lowercase()) >= KEEP && plan(m.value, head, env, null, true).fix != null) kept.add(m.value)
        }
        // Second look, now that the neighbours are known.
        for (k in ms.indices) {
            if (!can[k] || rep[k] != null) continue
            val w = ms[k].value
            val low = w.lowercase()
            val head = body.substring(0, ms[k].range.first)
            if (env.count(low) >= 2 || (w[0].isUpperCase() && !startsSentence(head))) continue
            fun cased(s: String) = if (w[0].isUpperCase()) s.replaceFirstChar { it.uppercase() } else s
            val nextOk = k + 1 < ms.size && can[k + 1] && ms[k + 1].range.first - ms[k].range.last == 2 && body[ms[k].range.last + 1] == ' '
            val prevOk = k > 0 && can[k - 1] && ms[k].range.first - ms[k - 1].range.last == 2 && body[ms[k].range.first - 1] == ' '
            // A short rare word before a word that shows what was meant: "cor example".
            if (nextOk) Glide.retro(prevWord(head), w, rep[k + 1] ?: ms[k + 1].value)?.let { rep[k] = cased(it) }
            // A real word that is the wrong one here: "more then".
            if (rep[k] == null && prevOk) Pairs.confusedFor((rep[k - 1] ?: ms[k - 1].value).lowercase(), low)?.let { rep[k] = cased(it) }
        }
        val out = StringBuilder()
        val changes = ArrayList<String>()
        var at = 0
        for ((k, m) in ms.withIndex()) {
            val r = rep[k] ?: continue
            out.append(body, at, m.range.first).append(r)
            at = m.range.last + 1
            changes.add(m.value + " → " + r)
        }
        out.append(body, at, body.length)
        return Result(out.toString(), changes, kept.distinct(), can.count { it })
    }
}
