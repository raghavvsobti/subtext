package app.subtext

import kotlin.math.hypot

/** Word list plus the slide-to-type decoder. Pure Kotlin, so it runs in unit tests. */
/** Word pairs: which word tends to follow which. Built from 2.5 million words of chat, web and news text, plus your own typing. */
object Pairs {
    private var next = HashMap<String, Array<String>>()
    private var counts = HashMap<String, IntArray>()
    private val mine = HashMap<String, Int>()
    @Volatile var ready = false

    fun load(lines: Sequence<String>) {
        val nx = HashMap<String, Array<String>>(16000)
        val ct = HashMap<String, IntArray>(16000)
        val intern = HashMap<String, String>()
        for (line in lines) {
            val tab = line.indexOf('\t')
            if (tab <= 0) continue
            val a = line.substring(0, tab)
            if (a == "<s>") continue
            val parts = line.substring(tab + 1).split(' ')
            val ws = ArrayList<String>(parts.size)
            val cs = IntArray(parts.size)
            for ((i, p) in parts.withIndex()) {
                val c = p.lastIndexOf(':')
                if (c <= 0) continue
                val w = p.substring(0, c)
                ws.add(intern.getOrPut(w) { w })
                cs[i] = p.substring(c + 1).toIntOrNull() ?: 0
            }
            nx[intern.getOrPut(a) { a }] = ws.toTypedArray()
            ct[a] = cs
        }
        next = nx
        counts = ct
        ready = true
    }

    fun setMine(m: Map<String, Int>) { synchronized(mine) { mine.clear(); mine.putAll(m) } }
    fun mineSnapshot(): Map<String, Int> = synchronized(mine) { HashMap(mine) }

    /** Remembers a pair you typed. Returns true when the store changed. */
    fun learn(a: String, b: String): Boolean {
        if (a.isEmpty() || b.isEmpty()) return false
        synchronized(mine) {
            val k = "$a $b"
            mine[k] = (mine[k] ?: 0) + 1
            if (mine.size > 3000) mine.entries.sortedBy { it.value }.take(500).forEach { mine.remove(it.key) }
        }
        return true
    }

    fun count(a: String?, b: String): Int {
        if (a == null) return 0
        val ws = next[a]
        var c = 0
        if (ws != null) for (i in ws.indices) if (ws[i] == b) { c = counts[a]!![i]; break }
        val m = synchronized(mine) { mine["$a $b"] ?: 0 }
        return c + m * 20
    }

    /** Score boost for `w` after `prev`. 0 when the pair is unknown. */
    fun bonus(prev: String?, w: String): Float {
        val c = count(prev, w)
        return if (c <= 0) 0f else minOf(0.55f * Math.log10(1.0 + c).toFloat(), 1.6f)
    }

    /** Likely next words after `prev`, your own pairs first. */
    fun predict(prev: String, n: Int): List<String> {
        val own = synchronized(mine) {
            mine.entries.filter { it.key.startsWith("$prev ") && it.value >= 2 }.sortedByDescending { it.value }.map { it.key.substring(prev.length + 1) }
        }
        return (own + (next[prev]?.toList() ?: emptyList())).distinct().take(n)
    }

    private val confusables = listOf(
        listOf("their", "there", "they're"), listOf("your", "you're"), listOf("its", "it's"), listOf("then", "than"),
        listOf("were", "where", "we're"), listOf("lose", "loose"), listOf("whose", "who's"), listOf("to", "too"),
        listOf("quite", "quiet"), listOf("affect", "effect"), listOf("accept", "except")
    )

    /** A commonly confused word the context clearly favors over the one typed, e.g. "over their" to "over there". */
    fun confusedFor(prev: String?, w: String): String? {
        if (prev == null) return null
        val set = confusables.firstOrNull { it.contains(w) } ?: return null
        val have = count(prev, w)
        var best: String? = null
        var bestC = 0
        for (alt in set) if (alt != w) { val c = count(prev, alt); if (c > bestC) { bestC = c; best = alt } }
        return if (best != null && bestC >= 10 && bestC >= 8 * maxOf(1, have)) best else null
    }
}

object Glide {
    class W(val word: String, val letters: String, val freq: Float)

    private var words: List<W> = emptyList()
    private val byEnds = HashMap<Int, ArrayList<W>>()
    private const val N = 28
    var freqWeight = 0.14f

    private var freq = HashMap<String, Float>()
    private var byLen: Array<Array<W>> = emptyArray()
    private var common: Array<W> = emptyArray()
    /** Which word lists are loaded, e.g. "en" or "en+hi". */
    @Volatile var tag = ""

    val ready: Boolean get() = words.isNotEmpty()
    val size: Int get() = words.size
    private var rareLong: Map<Char, Array<W>> = emptyMap()
    private val slang: Set<String> by lazy { SLANG.split(' ').toHashSet() }
    private fun guarded(w: String) = protect.contains(w) || slang.contains(w)

    /** Lines of "word frequency", most frequent first. */
    /** Texting words the general word list lacks or ranks too low. */
    private const val SLANG = "lol lmao lmfao rofl omg omw idk ikr imo imho tbh ngl smh fr rn btw brb gtg ttyl wyd hbu wbu ily ty tysm np nvm jk irl fyi asap dm dms bff bae bro bruh sis fam lit lowkey highkey sus mid bet yolo fomo goat vibe vibes stan slay deadass bussin nocap ur u r y k kk okk okkk hmu tho thru gonna wanna gotta kinda sorta dunno lemme gimme ya yall y'all haha hahaha hehe lmk ofc pls plz thx wassup sup yep nope yup welp ugh hmm mhm aww ayy oof ig iirc afaik ok okay"

    fun load(lines: Sequence<String>, tag: String = "en") {
        val raw = ArrayList<W>(46000)
        val seen = HashMap<String, Float>(60000)
        val best = LinkedHashMap<String, Float>(60000)
        for (line in SLANG.split(' ').map { "$it 4.60" }.asSequence() + lines) {
            val sp = line.indexOf(' ')
            if (sp <= 0) continue
            val word = line.substring(0, sp)
            val f = line.substring(sp + 1).trim().toFloatOrNull() ?: continue
            if (f > (best[word] ?: -1f)) best[word] = f
        }
        for ((word, f) in best) {
            val sb = StringBuilder()
            for (ch in word) if (ch in 'a'..'z' && (sb.isEmpty() || sb[sb.length - 1] != ch)) sb.append(ch)
            if (sb.isEmpty()) continue
            seen[word] = f
            raw.add(W(word, if (sb.length == word.length) word else sb.toString(), f))
        }
        val list = raw.sortedByDescending { it.freq }
        val idx = HashMap<Int, ArrayList<W>>()
        for (w in list) {
            val l = w.letters
            if (l.length >= 2) idx.getOrPut((l[0] - 'a') * 26 + (l[l.length - 1] - 'a')) { ArrayList() }.add(w)
        }
        byEnds.clear()
        byEnds.putAll(idx)
        byLen = Array(20) { n -> list.filter { it.word.length == n && it.word.all { ch -> ch in 'a'..'z' } }.toTypedArray() }
        common = list.filter { it.freq >= 4.4f && it.word.length in 5..15 && it.word.all { ch -> ch in 'a'..'z' } }.toTypedArray()
        // Rarer long words, looked up by first letter: "configurable", "autocorrect".
        rareLong = list.filter { it.freq >= 2.9f && it.freq < 4.4f && it.word.length in 7..16 && it.word.all { ch -> ch in 'a'..'z' } }
            .groupBy { it.word[0] }.mapValues { it.value.toTypedArray() }
        freq = seen
        words = list
        this.tag = tag
    }

    /** Which keys touch which, from the real layout: the middle row sits half a key in, the bottom row one and a half. */
    private val near: Array<BooleanArray> = run {
        val rows = listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f)
        val x = FloatArray(26); val r = IntArray(26)
        for ((ri, row) in rows.withIndex()) for ((i, ch) in row.first.withIndex()) { x[ch - 'a'] = row.second + i + 0.5f; r[ch - 'a'] = ri }
        Array(26) { a -> BooleanArray(26) { b -> a != b && Math.abs(r[a] - r[b]) <= 1 && Math.abs(x[a] - x[b]) <= 1.01f } }
    }
    private fun adjacent(a: Char, b: Char): Boolean = a in 'a'..'z' && b in 'a'..'z' && near[a - 'a'][b - 'a']

    private fun isVowel(c: Char) = c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u'

    /**
     * How far apart two words are as typing mistakes. A neighbouring key costs 0.5, swapped letters 0.7,
     * a wrong vowel 0.7, a doubled or dropped double letter 0.6, anything else 1. Returns 99 when over `max`.
     */
    private fun slipCost(a: String, b: String, max: Float): Float {
        val n = a.length; val m = b.length
        if (Math.abs(n - m) > max + 0.5f) return 99f
        var p2 = FloatArray(m + 1)
        var p1 = FloatArray(m + 1) { it.toFloat() }
        var cur = FloatArray(m + 1)
        for (i in 1..n) {
            cur[0] = i.toFloat()
            var rowMin = cur[0]
            val ca = a[i - 1]
            for (j in 1..m) {
                val cb = b[j - 1]
                val subCost = if (ca == cb) 0f else if (adjacent(ca, cb)) 0.5f else if (isVowel(ca) && isVowel(cb)) 0.7f else 1f
                val del = p1[j] + (if (i > 1 && ca == a[i - 2]) 0.6f else 1f)          // an extra letter in what was typed
                val ins = cur[j - 1] + (if (j > 1 && cb == b[j - 2]) 0.6f else 1f)     // a letter that was left out
                var v = minOf(del, ins, p1[j - 1] + subCost)
                if (i > 1 && j > 1 && ca == b[j - 2] && a[i - 2] == cb && ca != cb) v = minOf(v, p2[j - 2] + 0.7f)
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > max) return 99f
            val t = p2; p2 = p1; p1 = cur; cur = t
        }
        return if (p1[m] <= max) p1[m] else 99f
    }

    /** Finger positions for each letter of the word being typed, plus key centers. NaN marks a letter with no tap. */
    class Taps(val xs: FloatArray, val ys: FloatArray, val cx: FloatArray, val cy: FloatArray, val keyW: Float)

    fun freqOf(w: String): Float = freq[w.lowercase()] ?: 0f

    // Weights of the typing model. Tuned on simulated typing, see TypingSim.
    @Volatile var fingerWeight = 1.0f
    @Volatile var subBonus = 1.2f
    @Volatile var perExtraSlip = 0.1f
    @Volatile var rareMargin = 2.4f

    private class Hit(val word: String, val score: Float, val freq: Float, val slips: Int)

    /**
     * Reads the whole word from where the fingers landed. Every same-length word whose letters all sit near the taps
     * is a candidate, so several missed keys in one word are no harder than one.
     */
    private fun spatial(w: String, tp: Taps, prev: String?, minF: Float, maxSlips: Int): Hit? {
        val n = w.length
        if (n >= byLen.size) return null
        val k2 = tp.keyW * tp.keyW
        val own = FloatArray(n) { i ->
            val dx = tp.xs[i] - tp.cx[w[i] - 'a']; val dy = tp.ys[i] - tp.cy[w[i] - 'a']
            -1.6f * (dx * dx + dy * dy) / k2
        }
        var best: Hit? = null
        for (c in byLen[n]) {
            if (c.freq < minF) continue
            val cw = c.word
            var slips = 0
            var sum = 0f
            var ok = true
            for (i in 0 until n) {
                val ch = cw[i]
                if (ch == w[i]) continue
                val dx = tp.xs[i] - tp.cx[ch - 'a']; val dy = tp.ys[i] - tp.cy[ch - 'a']
                val l = -1.6f * (dx * dx + dy * dy) / k2
                if (l < -3.4f || ++slips > maxSlips) { ok = false; break }
                sum += l - own[i]
            }
            if (!ok || slips == 0) continue
            val score = c.freq + subBonus - perExtraSlip * (slips - 1) + fingerWeight * sum + Pairs.bonus(prev, cw)
            if (best == null || score > best.score) best = Hit(cw, score, c.freq, slips)
        }
        return best
    }

    /** Edit distance with swaps, capped: returns max + 1 when the words are further apart. */
    private fun distance(a: String, b: String, max: Int): Int {
        val n = a.length; val m = b.length
        if (Math.abs(n - m) > max) return max + 1
        var p2 = IntArray(m + 1)
        var p1 = IntArray(m + 1) { it }
        var cur = IntArray(m + 1)
        for (i in 1..n) {
            cur[0] = i
            var rowMin = i
            for (j in 1..m) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                var v = minOf(p1[j] + 1, cur[j - 1] + 1, p1[j - 1] + cost)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) v = minOf(v, p2[j - 2] + 1)
                cur[j] = v
                if (v < rowMin) rowMin = v
            }
            if (rowMin > max) return max + 1
            val t = p2; p2 = p1; p1 = cur; cur = t
        }
        return p1[m]
    }

    /** True when every letter of `w` appears in `c`, counted. */
    private fun lettersWithin(w: String, c: String): Boolean {
        val n = IntArray(26)
        for (ch in c) if (ch in 'a'..'z') n[ch - 'a']++
        for (ch in w) { if (ch !in 'a'..'z' || --n[ch - 'a'] < 0) return false }
        return true
    }

    private val tripled = Regex("(.)\\1\\1+")

    fun correct(word: String, isKnown: (String) -> Boolean, prev: String? = null, taps: Taps? = null): String? {
        val w = word.lowercase()
        if (w.length < 2 || w.length > 18 || !ready) return null
        if (w.any { it !in 'a'..'z' }) return null
        if (isKnown(w)) return null
        val tp = taps?.takeIf { it.xs.size == w.length && it.xs.none { x -> x.isNaN() } }
        val fw = freq[w]
        if (fw != null) {
            // A real but rare word, typed with the fingers leaning on other keys: "fir" on the i/o border is "for".
            if (fw >= 4.4f || guarded(w)) return null
            // Two letters the wrong way round: "fo" is "of", "si" is "is".
            if (w.length == 2 && w[0] != w[1]) {
                val sw = "" + w[1] + w[0]
                if ((freq[sw] ?: 0f) >= 6.3f && fw <= 4.2f) return sw
            }
            if (tp == null) return null
            val h = spatial(w, tp, prev, maxOf(5.0f, fw + 1.0f), if (w.length <= 4) 1 else 2) ?: return null
            return if (h.score - subBonus >= fw + Pairs.bonus(prev, w) + rareMargin) h.word else null
        }
        tripled.find(w)?.let { m ->
            // Stretched at the end is on purpose: "sooo", "yesss". Inside a word it is a stuck finger: "helllo".
            if (m.range.last == w.length - 1) return null
            val two = tripled.replace(w) { it.groupValues[1] + it.groupValues[1] }
            val one = tripled.replace(w) { it.groupValues[1] }
            return if (freq.containsKey(two)) two else if (freq.containsKey(one)) one else null
        }
        // Short unknown words: only a neighbouring key or swapped letters. Rare real ones wait for retro().
        if (w.length <= 3) return shortFix(w, 0f, prev, taps)
        var best: String? = null
        var bestScore = 0f
        // Long words have few lookalikes, so rarer fixes are safe there.
        val minF = if (w.length >= 8) 3.0f else if (w.length >= 6) 3.4f else 3.8f
        val accept = if (w.length >= 8) 3.2f else if (w.length >= 6) 3.8f else 4.3f
        var bestDoubled = false
        fun offer(c: String, bonus: Float, doubled: Boolean = false) {
            val f = freq[c] ?: return
            if (f < minF) return
            val score = f + bonus + Pairs.bonus(prev, c)
            if (score > bestScore) { bestScore = score; best = c; bestDoubled = doubled }
        }
        val sb = StringBuilder(w)
        for (i in 0 until w.length - 1) {                       // swapped neighbours: "taht"
            if (w[i] == w[i + 1]) continue
            sb.setCharAt(i, w[i + 1]); sb.setCharAt(i + 1, w[i])
            offer(sb.toString(), 1.2f)
            sb.setCharAt(i, w[i]); sb.setCharAt(i + 1, w[i + 1])
        }
        if (tp != null) {                                        // wrong keys, judged by where the fingers landed
            spatial(w, tp, prev, minF, if (w.length <= 4) 2 else if (w.length <= 6) 3 else 4)?.let {
                if (it.score > bestScore) { bestScore = it.score; best = it.word }
            }
            // A wrong letter that is not a neighbour is a spelling mistake, not a finger slip: "definately".
            for (i in w.indices) {
                for (ch in 'a'..'z') {
                    if (ch == w[i] || adjacent(ch, w[i])) continue
                    sb.setCharAt(i, ch)
                    offer(sb.toString(), -0.6f)
                }
                sb.setCharAt(i, w[i])
            }
        } else {
            for (i in w.indices) {                               // wrong key, no finger data: "hrllo"
                for (ch in 'a'..'z') {
                    if (ch == w[i]) continue
                    sb.setCharAt(i, ch)
                    offer(sb.toString(), if (adjacent(ch, w[i])) 0.8f else -0.6f)
                }
                sb.setCharAt(i, w[i])
            }
            // Several neighbouring keys missed in one word, no finger data: "sneyenxe" is "sentence".
            val n = w.length
            val maxSlips = if (n <= 5) 2 else if (n <= 7) 3 else 4
            if (n < byLen.size) for (c in byLen[n]) {
                if (c.freq < (if (n <= 5) 5.0f else minF)) continue
                var slips = 0
                var ok = true
                for (i in 0 until n) {
                    val ch = c.word[i]
                    if (ch == w[i]) continue
                    if (!adjacent(ch, w[i]) || ++slips > maxSlips) { ok = false; break }
                }
                if (!ok || slips < 2) continue
                val score = c.freq + 0.8f - 1.2f * (slips - 1) + Pairs.bonus(prev, c.word)
                if (score > bestScore) { bestScore = score; best = c.word; bestDoubled = false }
            }
        }
        for (i in w.indices) {                                    // extra letter
            val bonus = when {
                i > 0 && w[i] == w[i - 1] -> 0.6f                                                    // doubled by accident
                i == 0 -> -0.8f                                                                      // a stray first letter is rare
                adjacent(w[i], w[i - 1]) || (i + 1 < w.length && adjacent(w[i], w[i + 1])) -> 0.2f   // two keys hit at once
                else -> -0.8f
            }
            offer(w.removeRange(i, i + 1), bonus)
        }
        for (i in 0..w.length) for (ch in 'a'..'z') {             // missing letter; a dropped double is the most common: "sory"
            val dbl = (i > 0 && ch == w[i - 1]) || (i < w.length && ch == w[i])
            offer(w.substring(0, i) + ch + w.substring(i), if (dbl) 1.0f else 0f, dbl)
        }

        // Two words run together: "ofthe", "thankyou". One-letter parts are rare, so they score lower.
        var split: String? = null
        var splitScore = 0f
        var splitMin = 5.0f
        for (i in 1 until w.length) {
            val a = w.substring(0, i)
            val b = w.substring(i)
            val fa = freq[a] ?: continue
            val fb = freq[b] ?: continue
            if ((a.length == 1 && a != "a" && a != "i") || (b.length == 1 && b != "a" && b != "i")) continue
            val sc = minOf(fa, fb) - (if (a.length == 1 || b.length == 1) 1f else 0f)
            if (sc > splitScore) { splitScore = sc; split = "$a $b" }
        }
        // A thumb that hit c, v, b, n or m in place of the space bar: "hellonthere".
        for (i in 2 until w.length - 2) {
            if (w[i] !in "cvbnm") continue
            if (tp != null && tp.ys[i] < tp.cy[w[i] - 'a']) continue   // the tap was in the upper half of the key, away from space
            val fa = freq[w.substring(0, i)] ?: continue
            val fb = freq[w.substring(i + 1)] ?: continue
            val sc = minOf(fa, fb)
            if ((i == 2 && fa < 5.5f) || (w.length - i - 1 == 2 && fb < 5.5f)) continue   // two-letter parts must be very common
            if (sc >= 4.5f && sc > splitScore) { splitScore = sc; splitMin = 4.5f; split = w.substring(0, i) + " " + w.substring(i + 1) }
        }
        // A split must clearly beat the best single-word fix. A dropped double letter ("buton") beats it outright.
        if (split != null && splitScore >= splitMin && !(bestDoubled && bestScore >= accept) && splitScore >= bestScore + 0.5f) return split
        if (bestScore >= accept) return best

        // Several slips in a longer word: "tommorow", "sneyenxe". The cheapest set of typing mistakes wins, then the commoner word.
        if (w.length in 6..15) {
            var b2: String? = null
            var s2 = -99f
            for (c in common) {
                if (c.freq - 1.7f <= s2) break                 // the cheapest possible match could not beat the best so far
                val cost = slipCost(w, c.word, 2.0f)
                if (cost > 2.0f) continue
                val score = c.freq - 3.5f * cost
                if (score > s2) { s2 = score; b2 = c.word }
            }
            // Rarer long words with the same first letter: "confograble" is "configurable".
            if (w.length >= 7) rareLong[w[0]]?.let { list ->
                for (c in list) {
                    val cost = slipCost(w, c.word, 2.0f)
                    if (cost <= 2.0f && c.freq - 3.5f * cost > s2) { s2 = c.freq - 3.5f * cost; b2 = c.word }
                }
            }
            if (b2 != null) return b2
        }
        // Short words: only dropped or swapped letters count, so every typed letter must be in the fix: "shlud" is "should".
        if (w.length in 4..5) {
            for (c in common) {
                if (c.freq < 5.0f) break
                if (c.word.length < w.length || c.word.length > w.length + 2) continue
                if (distance(w, c.word, 2) <= 2 && lettersWithin(w, c.word)) return c.word
            }
        }
        // Last resort for an unknown word: one neighbouring key or one swap away from a rarer word: "yypos" is "typos".
        if (w.length >= 5) {
            var b4: String? = null
            var s4 = 2.9f
            val t = StringBuilder(w)
            for (i in w.indices) {
                for (ch in 'a'..'z') if (adjacent(ch, w[i])) {
                    t.setCharAt(i, ch)
                    val f = freq[t.toString()]
                    if (f != null && f > s4) { s4 = f; b4 = t.toString() }
                }
                t.setCharAt(i, w[i])
            }
            if (b4 != null) return b4
        }
        return null
    }

    /** Words never treated as slips, e.g. Hinglish. */
    @Volatile var protect: Set<String> = emptySet()

    /**
     * Second look at a short, rare word once the next word is typed: "cor example" to "for example", "iz no" to "is no".
     * Fires only when the fixed pair is common and the typed pair never occurs.
     */
    fun retro(prev: String?, w1: String, w2: String): String? {
        val w = w1.lowercase()
        val next = w2.lowercase()
        val fw = freq[w] ?: return null
        if (w.length !in 2..4 || fw >= 3.6f || guarded(w) || w.any { it !in 'a'..'z' }) return null
        val typedPair = Pairs.count(w, next)
        var best: String? = null
        var bestScore = 0f
        fun offer(c: String, bonus: Float) {
            val f = freq[c] ?: return
            if (f < 5.0f || Pairs.count(c, next) < maxOf(5, 50 * typedPair)) return
            val score = f + bonus + 1.5f * Pairs.bonus(prev, c) + Pairs.bonus(c, next)
            if (score > bestScore) { bestScore = score; best = c }
        }
        val sb = StringBuilder(w)
        for (i in w.indices) for (ch in 'a'..'z') if (ch != w[i] && adjacent(ch, w[i])) {
            sb.setCharAt(i, ch); offer(sb.toString(), 0.8f); sb.setCharAt(i, w[i])
        }
        for (i in 0 until w.length - 1) if (w[i] != w[i + 1]) offer(w.substring(0, i) + w[i + 1] + w[i] + w.substring(i + 2), 1.0f)
        return best
    }

    /** Short words: only a neighbouring key or swapped letters, and only toward a common word. */
    private fun shortFix(w: String, fw: Float, prev: String?, taps: Taps?): String? {
        val tp = taps?.takeIf { it.xs.size == w.length }
        var best: String? = null
        var bestScore = 0f
        fun offer(c: String, bonus: Float) {
            val f = freq[c] ?: return
            if (f < 5.0f) return
            val score = f + bonus + Pairs.bonus(prev, c)
            if (score > bestScore) { bestScore = score; best = c }
        }
        val sb = StringBuilder(w)
        for (i in w.indices) for (ch in 'a'..'z') {
            if (ch == w[i]) continue
            val bonus = if (tp != null && !tp.xs[i].isNaN()) {
                val d = Math.hypot((tp.xs[i] - tp.cx[ch - 'a']).toDouble(), (tp.ys[i] - tp.cy[ch - 'a']).toDouble()).toFloat() / tp.keyW
                if (d > 1.25f) continue
                1.2f - 1.6f * d * d
            } else if (adjacent(ch, w[i])) 0.8f else continue
            sb.setCharAt(i, ch)
            offer(sb.toString(), bonus)
            sb.setCharAt(i, w[i])
        }
        for (i in 0 until w.length - 1) if (w[i] != w[i + 1]) {
            offer(w.substring(0, i) + w[i + 1] + w[i] + w.substring(i + 2), 1.0f)
        }
        // A dropped vowel in a three-letter word: "trn" is "turn", "frm" is "from".
        if (w.length == 3) for (i in 1..2) for (ch in "aeiou") {
            val c = w.substring(0, i) + ch + w.substring(i)
            if ((freq[c] ?: 0f) >= 5.2f) offer(c, 0.5f)
        }
        return if (best != null && bestScore >= 5.8f && bestScore >= fw + 2.8f) best else null
    }


    /** Most frequent words starting with the prefix. */
    /** Most likely words starting with the prefix, ranked by frequency and by the word before. */
    fun complete(prefix: String, n: Int, prev: String? = null): List<String> {
        val p = prefix.lowercase()
        if (p.isEmpty()) return emptyList()
        val found = ArrayList<W>(24)
        for (w in words) {
            if (w.word.length > p.length && w.word.startsWith(p)) {
                found.add(w)
                if (found.size >= 24) break
            }
        }
        return found.sortedByDescending { it.freq + 1.6f * Pairs.bonus(prev, it.word) }.take(n).map { it.word }
    }

    fun known(word: String): Boolean = freq.containsKey(word.lowercase())

    private fun resample(xs: FloatArray, ys: FloatArray, count: Int, ox: FloatArray, oy: FloatArray): Float {
        var total = 0f
        for (i in 1 until count) total += hypot(xs[i] - xs[i - 1], ys[i] - ys[i - 1])
        if (total <= 0f) {
            for (i in 0 until N) { ox[i] = xs[0]; oy[i] = ys[0] }
            return 0f
        }
        val step = total / (N - 1)
        ox[0] = xs[0]; oy[0] = ys[0]
        var seg = 1
        var acc = 0f
        var px = xs[0]
        var py = ys[0]
        var k = 1
        while (k < N - 1 && seg < count) {
            val d = hypot(xs[seg] - px, ys[seg] - py)
            if (acc + d >= step && d > 0f) {
                val t = (step - acc) / d
                px += (xs[seg] - px) * t
                py += (ys[seg] - py) * t
                ox[k] = px; oy[k] = py
                k++
                acc = 0f
            } else {
                acc += d
                px = xs[seg]; py = ys[seg]
                seg++
            }
        }
        while (k < N) { ox[k] = xs[count - 1]; oy[k] = ys[count - 1]; k++ }
        return total
    }

    private fun nearest(x: Float, y: Float, cx: FloatArray, cy: FloatArray, keyW: Float): IntArray {
        val order = (0 until 26).sortedBy { hypot(cx[it] - x, cy[it] - y) }
        return order.take(3).filter { hypot(cx[it] - x, cy[it] - y) < keyW * 1.7f }.toIntArray()
    }

    /**
     * Matches a finger path against the ideal path of each word. `cx`/`cy` hold the center of each letter key, a to z.
     * Returns up to 3 words, best first.
     */
    fun decode(xs: FloatArray, ys: FloatArray, count: Int, cx: FloatArray, cy: FloatArray, keyW: Float): List<String> {
        if (count < 2 || !ready) return emptyList()
        val gx = FloatArray(N)
        val gy = FloatArray(N)
        val gLen = resample(xs, ys, count, gx, gy)
        if (gLen < keyW * 0.5f) return emptyList()
        val starts = nearest(xs[0], ys[0], cx, cy, keyW)
        val ends = nearest(xs[count - 1], ys[count - 1], cx, cy, keyW)

        val ix = FloatArray(24)
        val iy = FloatArray(24)
        val rx = FloatArray(N)
        val ry = FloatArray(N)
        val best = ArrayList<Pair<Float, String>>()

        for (s in starts) for (e in ends) {
            val bucket = byEnds[s * 26 + e] ?: continue
            for (w in bucket) {
                val n = w.letters.length
                if (n > 24) continue
                for (i in 0 until n) { val c = w.letters[i] - 'a'; ix[i] = cx[c]; iy[i] = cy[c] }
                var iLen = 0f
                for (i in 1 until n) iLen += hypot(ix[i] - ix[i - 1], iy[i] - iy[i - 1])
                if (iLen > gLen * 1.6f + keyW || iLen < gLen * 0.55f - keyW) continue
                resample(ix, iy, n, rx, ry)
                var sum = 0f
                for (i in 0 until N) sum += hypot(rx[i] - gx[i], ry[i] - gy[i])
                val cost = sum / N / keyW + Math.abs(iLen - gLen) / keyW * 0.04f - freqWeight * w.freq
                best.add(cost to w.word)
            }
        }
        return best.sortedBy { it.first }.map { it.second }.distinct().take(3)
    }
}
