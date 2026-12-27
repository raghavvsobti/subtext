package app.subtext

/**
 * Reads one word from three things at once: where the fingers landed, which words exist, and the words before it.
 * "gai" after "kya kar raha" is "hai", though "gai" is a word too. Every score is a log10 probability, so they add up.
 */
object Touch {
    /** A word that could have been meant. `touch` is how well it fits the taps, `prior` how likely it is after the words before. */
    class Cand(val word: String, val touch: Float, val prior: Float) { val score = touch + trust * prior }

    // Tuned on simulated typing of text the model never saw. See LiveEval.
    @Volatile var spread = 1.8f       // how fast a key gets unlikely with distance from the tap
    @Volatile var missed = 2.4f       // a letter left out
    @Volatile var extra = 2.6f        // a letter too many
    @Volatile var swapped = 2.0f
    @Volatile var unknown = -8.0f     // what an unknown word counts as
    @Volatile var margin = 0.9f       // how much better a word must be before a real word is replaced
    @Volatile var mix = 0.75f         // the sentence model's share. The rest is plain word frequency
    @Volatile var nameMargin = 1.2f
    private const val FAR = 3.6f
    private const val VOWEL = 2.5f
    /** How much the words before count against the fingers. Below 1, since no model reads minds. */
    @Volatile var trust = 0.65f
    @Volatile var leap = 4.4f
    @Volatile var side = 0.7f
    @Volatile var selfRare = 0.25f

    /** Cost of reading tap `i` as each letter. */
    private fun costs(w: String, tp: Glide.Taps?): Array<FloatArray> = Array(w.length) { i ->
        FloatArray(26) { k ->
            val ch = 'a' + k
            val far = if (Glide.isVowel(ch) && Glide.isVowel(w[i])) VOWEL else FAR
            if (tp != null && !tp.xs[i].isNaN()) {
                val dx = tp.xs[i] - tp.cx[k]; val dy = tp.ys[i] - tp.cy[k]
                val d = spread * (dx * dx + dy * dy) / (tp.keyW * tp.keyW)
                if (ch == w[i]) d else minOf(d, far)
            } else if (ch == w[i]) 0f else if (Glide.adjacent(ch, w[i])) 1.4f else far
        }
    }

    /** The cheapest way to get from the taps to the word, or 99 when it costs more than `max`. */
    private fun fit(w: String, c: String, cost: Array<FloatArray>, max: Float, rows: Array<FloatArray>): Float {
        val n = w.length; val m = c.length
        var p2 = rows[0]; var p1 = rows[1]; var cur = rows[2]
        p1[0] = 0f
        for (j in 1..m) p1[j] = if (j > 2) 99f else p1[j - 1] + missed + if (j == 1) 0.6f else 0f
        for (i in 1..n) {
            val lo = maxOf(1, i - 2); val hi = minOf(m, i + 2)
            cur[0] = if (i > 2) 99f else i * (extra + 0.4f)
            if (lo > 1) cur[lo - 1] = 99f
            var least = if (lo == 1) cur[0] else 99f
            val row = cost[i - 1]
            for (j in lo..hi) {
                val k = c[j - 1] - 'a'
                var v = p1[j - 1] + row[k]
                val del = p1[j] + if (i > 1 && w[i - 1] == w[i - 2]) extra - 0.9f else extra
                if (del < v && j <= i + 1) v = del
                val ins = cur[j - 1] + if (j > 1 && c[j - 1] == c[j - 2]) missed - 0.8f else missed
                if (ins < v) v = ins
                if (i > 1 && j > 1 && c[j - 1] != c[j - 2]) {
                    val sw = p2[j - 2] + swapped + row[c[j - 2] - 'a'] + cost[i - 2][k]
                    if (sw < v) v = sw
                }
                cur[j] = v
                if (v < least) least = v
            }
            if (hi < m) cur[hi + 1] = 99f
            if (least > max) return 99f
            val t = p2; p2 = p1; p1 = cur; cur = t
        }
        return p1[m]
    }

    /** log10 P(word | the one or two words before). `own` is how often this user types it. */
    fun prior(w: Glide.W?, word: String, a: Int, b: Int, prev: String?, own: Int, typed: Boolean = false): Float {
        var p = 0.0
        if (w != null) {
            val id = Lm.id(word)
            val f = Glide.context(w)
            if (id > Lm.NAME && Lm.ready) {
                p += mix * Math.pow(10.0, (Lm.tri(a, b, id) - (if (typed) selfRare else 1f) * w.rarer).toDouble())
                p += (1 - mix) * Math.pow(10.0, f - 9.0)
            } else p += 0.4 * Math.pow(10.0, f - 9.0)
        }
        if (own in 2 until Fixer.KEEP) p += 1.2e-5 * minOf(own, 25)
        if (p <= 0.0) return unknown
        return maxOf(unknown, Math.log10(p).toFloat()) + if (prev != null) 0.8f * Pairs.own(prev, word) else 0f
    }

    /**
     * Every word near `word`, best first, with the typed word itself in the list. `prev` holds the one or two words before.
     */
    fun read(word: String, prev: String?, taps: Glide.Taps?, count: (String) -> Int): List<Cand> {
        val n = word.length
        val tp = taps?.takeIf { it.xs.size == n }
        val cost = costs(word, tp)
        val last = prev?.substringAfterLast(' ')
        val two = prev != null && prev.indexOf(' ') > 0
        val b = if (last == null) Lm.START else Lm.id(last)
        val a = if (last == null) -1 else if (two) Lm.id(prev!!.substringBefore(' ')) else Lm.START
        fun prior(w: Glide.W?, s: String, typed: Boolean = false) = prior(w, s, a, b, last, count(s), typed)
        val limit = if (n <= 3) 4.2f else if (n <= 5) 5.0f else 6.2f
        val floor = if (n <= 3) 3.6f else if (n <= 5) 3.0f else 2.4f
        // What the first letter has to be, or nearly be, for a word to stand a chance.
        val c0 = cost[0]; val c1 = cost[minOf(1, n - 1)]
        val start = FloatArray(26) { minOf(c0[it], extra + c1[it], swapped + c1[it]) }
        var own = 0f
        for (i in 0 until n) own += cost[i][word[i] - 'a']
        val self = Cand(word, -own, prior(Glide.entry(word), word, true))
        val out = ArrayList<Cand>()
        val rows = Array(3) { FloatArray(24) { 99f } }
        var best = -99f
        for (m in maxOf(2, n - (if (n >= 7) 2 else 1))..n + (if (n >= 6) 2 else 1)) for (first in 0 until 26) for (c in Glide.ofLength(m, first)) {
            // The first letter left out: only for common words.
            if (start[first] > 3.1f && (m <= n || m < 4 || c.freq < 4.6f)) break
            // Nothing this rare or rarer is able to win any more.
            if (c.freq < floor) break
            val key = c.keys
            if (start[first] > 3.1f && missed + c0[key[1] - 'a'] > limit - 1f) continue
            var t = fit(word, key, cost, limit, rows)
            if (t > limit || c.word == word) continue
            if (key !== c.word) t += 0.3f
            // Short and second spellings, like "krte", are only offered to people who write them.
            if (c.rarer > 0.3f && count(c.word) < 2) t += side
            val k = Cand(c.word, -t, prior(c, c.word))
            if (k.score > best) best = k.score
            if (k.score > best - 4f) out.add(k)
        }
        // Two words run together, with the space missed or hit as a letter of the bottom row.
        if (n >= 4) for (i in 1 until n) {
            pair(word, 0, i, i, 2.6f, cost, a, b, count)?.let { out.add(it) }
            if (i in 2..n - 3 && word[i] in "cvbnm" && (tp == null || tp.ys[i].isNaN() || tp.ys[i] >= tp.cy[word[i] - 'a']))
                pair(word, 0, i, i + 1, 2.2f, cost, a, b, count)?.let { out.add(it) }
        }
        out.sortByDescending { it.score }
        return listOf(self) + out.take(14)
    }

    private fun pair(w: String, s: Int, e: Int, s2: Int, price: Float, cost: Array<FloatArray>, a: Int, b: Int, count: (String) -> Int): Cand? {
        val x = w.substring(s, e); val y = w.substring(s2)
        if (x.length == 1 && x != "a" && x != "i" || y.length == 1 && y != "a" && y != "i") return null
        val p = Glide.entry(x) ?: return null; val q = Glide.entry(y) ?: return null
        if (Glide.together(x, y) ?: 0f < 4.4f) return null
        val ix = Lm.id(x); val iy = Lm.id(y)
        if (ix <= Lm.NAME || iy <= Lm.NAME) return null
        var t = price
        for (i in 0 until e) t += cost[i][w[i] - 'a']
        for (i in s2 until w.length) t += cost[i][w[i] - 'a']
        return Cand("$x $y", -t, prior(p, x, a, b, null, count(x)) + prior(q, y, b, ix, null, count(y)))
    }

    /** How many slips per letter it takes to get from the taps to `to`. */
    fun strain(word: String, to: String, taps: Glide.Taps?): Float {
        val key = to.lowercase().replace("'", "")
        if (key.length !in 2..20 || word.length !in 2..20 || key.any { it !in 'a'..'z' } || word.any { it !in 'a'..'z' }) return 99f
        return fit(word, key, costs(word, taps?.takeIf { it.xs.size == word.length }), 20f, Array(3) { FloatArray(24) { 99f } }) / word.length
    }
    @Volatile var maxStrain = 0.62f

    /** What the typed word should become, or null when it stands. */
    fun pick(cands: List<Cand>, known: Boolean, name: Boolean): String? {
        val self = cands[0]
        val top = cands.getOrNull(1) ?: return null
        val need = if (name) margin + nameMargin else if (known) margin else 0f
        // A word nobody knows, typed with steady fingers, is a name or a new word more often than three slips at once.
        if (!known && self.touch - top.touch > leap) return null
        return if (top.score >= self.score + need) top.word else null
    }
}
