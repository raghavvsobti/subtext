package app.subtext

/**
 * Reads a whole sentence and asks which words were meant. A real word can be the wrong one: "required go be sent" is
 * "required to be sent". Every word gets a list of words one slip away, and the language model picks the likeliest sentence.
 * A change must beat the words as typed by more than the slip costs, so correct sentences stay as they are.
 */
object Sense {
    /** `fixed` tokens are read for context and never changed. `typed` is what the finger produced when `word` is already a fix. */
    class Tok(val word: String, val fixed: Boolean, val typed: String? = null, val extra: Float = 0f)

    @Volatile var scale = 1.15f

    private class Cand(val word: String, val id: Int, val cost: Float)
    private class Path(val a: Int, val b: Int, val score: Float, val from: Path?, val cand: Cand?)

    private val sets: Map<String, List<Pair<String, Float>>> = HashMap<String, MutableList<Pair<String, Float>>>().apply {
        fun link(a: String, b: String, c: Float) { getOrPut(a) { ArrayList() }.add(b to c) }
        for (g in ("their there they're;your you're;its it's;then than;were where we're;lose loose;whose who's;to too two;quite quiet;affect effect;" +
            "accept except;advice advise;weather whether;brake break;hear here;know now;right write;piece peace;by buy bye;off of;suppose supposed;" +
            "use used;a an;past passed;week weak;meet meat;wait weight;whole hole;sea see;knew new;are our;cant can't;wont won't;were we're;" +
            "well we'll;ill i'll;id i'd;hell he'll;shell she'll;lets let's;were was;threw through;though through thought;desert dessert;principal principle").split(';')) {
            val w = g.split(' ')
            for (x in w) for (y in w) if (x != y) link(x, y, 1.7f)
        }
        for (g in "send sent;lend lent;spend spent;build built;thing think;live life;breath breathe;choose chose;lead led;every very;quit quite;there three;loose lost;bought brought;fell feel;felt left;add ad;won one;sale sell;costumer customer;been being;bored board".split(';')) { val (x, y) = g.split(' '); link(x, y, 1.9f); link(y, x, 1.9f) }
        for (g in "of have;of 've;is are;are is;has have;have has;do does;does do;was were;dont doesn't;don't doesn't;an and;me my".split(';')) { val (x, y) = g.split(' '); link(x, y, 2.6f) }
        // Rare on purpose, common by accident.
        for (g in "form from;fro for;ad and;od of;tot to;si is;ti it;ot to;hte the;adn and;yo you;u you;ur your;te the;tha that;thats that's".split(';')) { val (x, y) = g.split(' '); link(x, y, 1.2f) }
    }

    /** The words one slip away from `w`, each with what the slip costs. */
    private fun near(w: String, minF: Float): HashMap<String, Float> {
        val out = HashMap<String, Float>()
        fun offer(c: String, cost: Float) {
            val e = Glide.entry(c) ?: return
            if (maxOf(e.fe, e.fh) < minF || Glide.freqOf(c) < minF) return
            val o = out[c]
            if (o == null || o > cost) out[c] = cost
        }
        val n = w.length
        val sb = StringBuilder(w)
        for (i in 0 until n) {
            for (ch in 'a'..'z') if (ch != w[i]) {
                sb.setCharAt(i, ch)
                offer(sb.toString(), if (Glide.adjacent(ch, w[i])) 2.5f else if (Glide.isVowel(ch) && Glide.isVowel(w[i])) 3.2f else 4.0f)
            }
            sb.setCharAt(i, w[i])
            if (i + 1 < n && w[i] != w[i + 1]) offer(w.substring(0, i) + w[i + 1] + w[i] + w.substring(i + 2), 2.6f)
            if (n > 2) offer(w.removeRange(i, i + 1), if (i > 0 && w[i] == w[i - 1]) 2.5f else if (i > 0 && Glide.adjacent(w[i], w[i - 1]) || i + 1 < n && Glide.adjacent(w[i], w[i + 1])) 2.9f else 3.6f)
        }
        for (i in 0..n) for (ch in 'a'..'z')
            offer(w.substring(0, i) + ch + w.substring(i), if (i > 0 && ch == w[i - 1] || i < n && ch == w[i]) 2.5f else if (i == n) 3.4f else 3.0f)
        return out
    }

    /** Small Hindi words that look like slips of other small words. In a Hindi sentence they stand as typed. */
    private val hindiSmall = "si so to me is us ab ne hi de jo ke ki ka ko se na aur ya le do ho tu".split(' ').toHashSet()

    /** Consonants only. Two Hindi spellings with the same skeleton are a choice, not a mistake: khana, khaana. */
    private fun skeleton(w: String): String {
        val sb = StringBuilder()
        for (c in w) if (!Glide.isVowel(c) && c != 'h' && c != 'y' && (sb.isEmpty() || sb.last() != c)) sb.append(c)
        return sb.toString()
    }

    private fun options(t: Tok, conf: Boolean): List<Cand> {
        val w = t.word
        val id = Lm.id(w)
        val e = Glide.entry(w)
        // Letters like "zn" or "kw" sit in word lists but nobody types them on purpose.
        val junk = t.typed == null && id == Lm.UNK && e != null && !Glide.isGuarded(w) &&
            (w.length <= 3 && e.freq < 4.2f || w.length <= 4 && e.fe <= 0f && e.fh < 4.2f)
        val self = Cand(w, id, if (junk) 2.2f * scale else 0f)
        if (t.typed == null && Glide.hindi > 0.5f && w in hindiSmall) return listOf(self)
        if (t.fixed || w.any { it !in 'a'..'z' && it != '\'' }) return listOf(self)
        // A word the model has never seen gives no evidence either way.
        if (id <= Lm.NAME && t.typed == null && !junk) return listOf(self)
        val src = t.typed ?: w
        val hindi = e != null && e.fh > 0f && Glide.freqOf(w) > e.fe
        val sk = if (e != null && e.fh > 0f) skeleton(w) else null
        val out = ArrayList<Cand>()
        out.add(self)
        // Slips rarely turn one long real word into another, so long words need more evidence.
        val base = if (t.typed != null) -2.4f else t.extra + (if (hindi && !junk) hindiExtra else 0f) + longExtra * maxOf(0, w.length - 4)
        fun add(c: String, cost: Float) {
            if (c == w) return
            val k = Lm.id(c)
            if (k <= Lm.NAME) return
            if (sk != null && sk.length >= 2 && !junk && t.typed == null && (Glide.entry(c)?.fh ?: 0f) > 0f && skeleton(c) == sk) return
            out.add(Cand(c, k, maxOf(0.3f, cost * scale)))
        }
        if (!conf && src.length >= 2 && src.all { it in 'a'..'z' })
            for ((c, cost) in near(src, if (src.length <= 3) 4.6f else 3.6f)) {
                val plural = t.typed == null && (c == w + "s" || w == c + "s")
                add(c, cost + base + if (plural) 1.2f else 0f)
            }
        sets[w]?.forEach { (c, cost) -> if (out.none { it.word == c && it.cost <= cost * scale }) add(c, cost + t.extra + if (hindi) 1.2f else 0f) }
        if (out.size > 25) { val keep = out.drop(1).sortedByDescending { 0.5f * Lm.uni(it.id) - it.cost }.take(24); return listOf(self) + keep }
        return out
    }

    @Volatile var hindiExtra = 1.0f
    @Volatile var longExtra = 0.5f

    /** Returns the better word for each token, or null where the typed one stands. `open` means the sentence is still being typed. */
    fun read(toks: List<Tok>, open: Boolean = false, confusedOnly: Boolean = false): Array<String?> {
        val res = arrayOfNulls<String>(toks.size)
        if (!Lm.ready || toks.isEmpty()) return res
        val opts = toks.map { options(it, confusedOnly) }
        if (opts.all { it.size == 1 }) return res
        var beam = listOf(Path(-1, Lm.START, 0f, null, null))
        for (o in opts) {
            val nx = ArrayList<Path>(beam.size * o.size)
            for (p in beam) for (c in o) {
                val own = if (p.cand != null) 0.7f * Pairs.own(p.cand.word, c.word) else 0f
                nx.add(Path(p.b, c.id, p.score + Lm.tri(p.a, p.b, c.id) - c.cost + own, p, c))
            }
            nx.sortByDescending { it.score }
            // The two newest words decide what follows, so only the best path for each pair matters.
            val seen = HashSet<Long>(); val keep = ArrayList<Path>(28)
            for (p in nx) { if (seen.add((p.a.toLong() shl 20) or p.b.toLong())) keep.add(p); if (keep.size >= 28) break }
            beam = keep
        }
        var best = beam.maxByOrNull { it.score + if (open) 0f else Lm.tri(it.a, it.b, Lm.START) } ?: return res
        var i = toks.size - 1
        while (best.cand != null) { val w = best.cand!!.word; if (w != toks[i].word) res[i] = w; best = best.from!!; i-- }
        return res
    }
}
