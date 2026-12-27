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
        val hinglish: Boolean = true,
        /** Where this user usually sits between English (0) and Hindi (1). */
        val hindi: Float = 0.35f,
        /** Capitalise names and places. */
        val names: Boolean = true
    )

    class Plan(val fix: String?, val why: String)
    class Result(val text: String, val changes: List<String>, val kept: List<String>, val checked: Int)

    const val KEEP = 100

    private val stretched = Regex("(.)\\1\\1")

    /** The last few words as the fingers gave them, so the next word is able to settle a close call. */
    private class Recent(val typed: String, val out: String, val cands: List<Touch.Cand>)
    private val recent = ArrayDeque<Recent>()
    private fun remember(typed: String, out: String, c: List<Touch.Cand>) = synchronized(recent) {
        recent.addLast(Recent(typed, out, c)); while (recent.size > 40) recent.removeFirst()
    }
    /** After an undo, a swipe or a tapped suggestion the word stands. */
    fun reset() = synchronized(recent) { recent.clear() }
    @Volatile var backMargin = 1.7f

    /** The word right before the end of `head`, lowercase, if one sits there in the same sentence. */
    fun prevWord(head: String): String? {
        val t = head.trimEnd()
        if (t.isEmpty() || !t.last().isLetter() && t.last() != '\'') return null
        var j = t.length
        while (j > 0 && (t[j - 1].isLetter() || t[j - 1] == '\'')) j--
        return t.substring(j).lowercase().takeIf { it.isNotEmpty() }
    }

    /** Up to two words before the end of `head`, for the language model. */
    fun prevTwo(head: String): String? {
        val b = prevWord(head) ?: return null
        val a = prevWord(head.trimEnd().dropLast(b.length)) ?: return b
        return "$a $b"
    }

    private fun startsSentence(head: String): Boolean = head.trimEnd().let { it.isEmpty() || it.last() in ".!?\n" }

    /** What one finished word should become. `head` is the text before it. */
    fun plan(word: String, head: String, env: Env, taps: Glide.Taps?, ignoreKept: Boolean = false, whole: Boolean = false): Plan {
        if (word.isEmpty() || word.length > 24) return Plan(null, "")
        val low = word.lowercase()
        val count = env.count(low)
        if (count >= KEEP && !ignoreKept) return Plan(null, "on your keep list")
        if (!whole) Glide.hindi = if (env.hinglish) Glide.hindiShare(head.takeLast(90), env.hindi) else 0f
        var rep = AutoFix.fix(word)
        val name = if (word == low) Proper.form(low) else null
        // Finger positions, spelling and the sentence, judged together.
        val plain = rep == null && Glide.ready && word.length in 2..18 && low.all { it in 'a'..'z' } && !word.drop(1).any { it.isUpperCase() } &&
            !(word[0].isUpperCase() && !startsSentence(head)) && !stretched.containsMatchIn(low) && !Glide.isSlang(low)
        var read: List<Touch.Cand>? = null
        if (plain) {
            val r = Touch.read(low, prevTwo(head), taps, env.count)
            read = r
            val isName = Proper.isName(low)
            val sys = !Glide.valid(low) && env.sysValid(low)
            val fix = if (sys) null else Touch.pick(r, Glide.known(low), isName)
            if (fix != null) {
                var f: String = if (env.names) Proper.form(fix) ?: fix else fix
                if (word[0].isUpperCase()) f = f.replaceFirstChar { it.uppercase() }
                if (f == "i" || f.startsWith("i ")) f = "I" + f.substring(1)
                if (!whole) remember(low, f.lowercase(), r)
                return Plan(f, "")
            }
            if (!whole) remember(low, low, r)
        }
        if (rep == null && name != null) return Plan(if (env.names) name else null, "a name or a place")
        // A capital letter mid-sentence is most likely a name. Leave it alone.
        val nameLike = word[0].isUpperCase() && !startsSentence(head)
        val known = Glide.valid(low)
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
            if (!nameLike && !own && !sysValid && !odd && !(read != null && known)) {
                rep = Glide.correct(word, { env.count(it) in 2 until KEEP || Proper.isName(it) }, prevTwo(head), taps)
                if (rep != null && read != null && !rep.contains(' ') && Touch.strain(low, rep, taps) > Touch.maxStrain + (if (Glide.lettersWithin(low, rep) && Glide.freqOf(rep) >= 5f) 0.35f else 0f)) rep = null
                // Nothing found: use the spell checker's fix when it is a common word a small slip away.
                if (rep == null && !known && !env.hinglish) {
                    val s2 = env.sysFix(low)
                    if (s2 != null && !s2.contains(' ') && Glide.freqOf(s2) >= 3.6f && Math.abs(s2.length - low.length) <= 2) rep = s2
                }
                // A misspelled name gets its capital too: "mumabi" is "Mumbai".
                if (rep != null && env.names) rep = Proper.form(rep) ?: rep
                if (rep != null && word[0].isUpperCase()) rep = rep.replaceFirstChar { it.uppercase() }
                if (rep != null && (rep.startsWith("i ") || rep == "i")) rep = "I" + rep.substring(1)
            }
        }
        return Plan(rep?.takeIf { it != word }, why)
    }

    /**
     * A second look at the words before the last one, now that the next word is known: "required go be" is "required to be".
     * `text` ends with the last finished word. Returns the end of the text and what it should become, or null.
     */
    fun back(text: String, env: Env): Pair<String, String>? {
        val tail = Regex("[A-Za-z']+(?: [A-Za-z']+){1,6}$").find(text) ?: return null
        if (tail.range.first > 0 && !text[tail.range.first - 1].isWhitespace()) return null
        val ws = tail.value.split(' ')
        Glide.hindi = if (env.hinglish) Glide.hindiShare(text.takeLast(90), env.hindi) else 0f
        val open = tail.range.first == 0 || startsSentence(text.substring(0, tail.range.first))
        val was = ws[ws.size - 2].lowercase()
        val rec = synchronized(recent) { recent.lastOrNull { it.out == was } }
        if (rec != null) {
            if (env.count(rec.typed) >= KEEP || ws[ws.size - 2].let { it[0].isUpperCase() && !(ws.size == 2 && open) && !Proper.isName(was) }) return null
            // Same scores as before, plus how well each candidate leads to the word that came after.
            val prev = prevTwo(text.dropLast(ws.last().length + 1 + was.length))
            val last = prev?.substringAfterLast(' ')
            val b = if (last == null) Lm.START else Lm.id(last)
            val next = Lm.id(ws.last().lowercase())
            fun total(c: Touch.Cand): Float {
                val w = c.word.substringAfterLast(' '); val p = if (c.word.contains(' ')) Lm.id(c.word.substringBefore(' ')) else b
                val id = Lm.id(w)
                return c.score + if (next <= Lm.NAME) 0f else if (id <= Lm.NAME) Lm.uni(next) else Lm.tri(p, id, next)
            }
            val now = rec.cands.firstOrNull { it.word == rec.out } ?: rec.cands[0]
            val top = rec.cands.maxByOrNull { total(it) }!!
            if (top.word == was || total(top) < total(now) + backMargin) return null
            val old = ws[ws.size - 2]
            var new = if (env.names) Proper.form(top.word) ?: top.word else top.word
            if (new == "i" || new.startsWith("i ")) new = "I" + new.substring(1)
            if (old[0].isUpperCase() && ws.size == 2 && open) new = new.replaceFirstChar { it.uppercase() }
            remember(rec.typed, new.lowercase(), rec.cands)
            return "$old ${ws.last()}" to "$new ${ws.last()}"
        }
        val toks = ws.mapIndexed { i, w ->
            val low = w.lowercase(); val c = env.count(low)
            val name = w[0].isUpperCase() && !(i == 0 && open)
            Sense.Tok(low, i != ws.size - 2 || c >= KEEP || name || Proper.isName(low), null, 0.9f + if (c >= 5) 0.4f else 0f)
        }
        val r = Sense.read(toks, true)[ws.size - 2] ?: return null
        val old = ws[ws.size - 2]
        val new = if (old[0].isUpperCase()) r.replaceFirstChar { it.uppercase() } else if (r == "i" || r.startsWith("i'")) "I" + r.substring(1) else r
        return "$old ${ws.last()}" to "$new ${ws.last()}"
    }

    /** Autocorrects a whole message. Links, handles, numbers and names stay as they are. */
    fun text(body: String, env: Env): Result {
        Glide.hindi = if (env.hinglish) Glide.hindiShare(body.takeLast(600), env.hindi) else 0f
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
            rep[k] = plan(m.value, head, env, null, false, true).fix
            if (rep[k] == null && env.count(m.value.lowercase()) >= KEEP && plan(m.value, head, env, null, true, true).fix != null) kept.add(m.value)
        }
        // Second look: the language model reads each sentence and finds real words that are the wrong ones.
        val toks = ArrayList<Sense.Tok>(); val at0 = ArrayList<Int>()
        fun flush() {
            Sense.read(toks).forEachIndexed { i, w ->
                val k = at0[i]
                if (w != null && k >= 0) rep[k] = if (ms[k].value[0].isUpperCase()) w.replaceFirstChar { it.uppercase() } else if (w == "i" || w.startsWith("i'")) "I" + w.substring(1) else w
            }
            toks.clear(); at0.clear()
        }
        for ((k, m) in ms.withIndex()) {
            val gap = body.substring(if (k > 0) ms[k - 1].range.last + 1 else 0, m.range.first)
            if (k > 0 && gap.any { it in ".!?;:\n" }) flush()
            if (gap.any { it.isDigit() }) { toks.add(Sense.Tok("0", true)); at0.add(-1) }
            val w = m.value; val low = w.lowercase(); val r = rep[k]?.lowercase()
            if (r != null && r.contains(' ')) { for (x in r.split(' ')) { toks.add(Sense.Tok(x, true)); at0.add(-1) }; continue }
            val c = env.count(low)
            val nameLike = w[0].isUpperCase() && !startsSentence(body.substring(0, m.range.first))
            val lock = !can[k] || c >= KEEP || nameLike || w.length > 1 && w.drop(1).any { it.isUpperCase() } || Proper.isName(r ?: low)
            // Your own frequent words need a little more evidence. A word already corrected is open to a better reading.
            toks.add(Sense.Tok(r ?: low, lock, if (r != null && AutoFix.fix(w) == null) low else null, if (c >= 5) 0.4f else 0f)); at0.add(k)
        }
        flush()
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
        val spelled = out.toString()
        if (!env.names) return Result(spelled, changes, kept.distinct(), can.count { it })
        val cased = Proper.apply(spelled) { env.count(it) >= KEEP }
        if (cased != spelled && cased.length == spelled.length) {
            for (m in Regex("[A-Za-z']+").findAll(spelled)) { val c = cased.substring(m.range.first, m.range.last + 1); if (c != m.value) changes.add(m.value + " → " + c) }
        }
        return Result(cased, changes, kept.distinct(), can.count { it })
    }
}
