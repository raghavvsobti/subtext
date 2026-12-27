package app.subtext

import kotlin.math.hypot

/** Which word tends to follow which: your own pairs, and the likely next words for the strip. */
object Pairs {
    private var next = HashMap<String, Array<String>>()
    private val mine = HashMap<String, Int>()
    @Volatile var ready = false

    /** Lines of "word, tab, likely next words", best first. */
    fun load(lines: Sequence<String>) {
        val nx = HashMap<String, Array<String>>(40000)
        val intern = HashMap<String, String>()
        for (line in lines) {
            val tab = line.indexOf('\t')
            if (tab > 0) nx[line.substring(0, tab)] = line.substring(tab + 1).split(' ').map { w -> intern.getOrPut(w) { w } }.toTypedArray()
        }
        next = nx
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
            if (mine.size > 4000) mine.entries.sortedBy { it.value }.take(700).forEach { mine.remove(it.key) }
        }
        return true
    }

    /** How strongly your own typing links the two words, 0 to 1.2. */
    fun own(a: String, b: String): Float {
        val c = synchronized(mine) { mine["$a $b"] ?: 0 }
        return if (c == 0) 0f else minOf(1.2f, 0.45f + 0.25f * c)
    }

    /**
     * Score boost for `w` after `prev`, from 0 to 1.6. `prev` holds one or two words. It measures how much likelier the
     * word is here than anywhere, so common words gain nothing by being common.
     */
    fun bonus(prev: String?, w: String): Float {
        if (prev == null) return 0f
        val last = prev.substringAfterLast(' ')
        var b = own(last, w)
        if (Lm.ready) {
            val c = Lm.id(w)
            if (c > Lm.NAME) {
                val two = prev.indexOf(' ')
                val p = if (two > 0) Lm.tri(Lm.id(prev.substring(0, two)), Lm.id(last), c) else Lm.bi(Lm.id(last), c)
                b = maxOf(b, 0.75f * (p - Lm.uni(c)))
            }
        }
        return b.coerceIn(0f, 1.6f)
    }

    /** Likely next words after `prev`, your own pairs first. */
    fun predict(prev: String, n: Int): List<String> {
        val own = synchronized(mine) {
            mine.entries.filter { it.key.startsWith("$prev ") && it.value >= 2 }.sortedByDescending { it.value }.map { it.key.substring(prev.length + 1) }
        }
        return (own + (next[prev]?.toList() ?: emptyList())).distinct().take(n)
    }
}

object Glide {
    /** `fe` and `fh`: how common the word is in English and in Hindi typed with English letters. 0 means it is not a word there. */
    class W(val word: String, val letters: String, val fe: Float, val fh: Float) {
        val freq = maxOf(fe, fh)
        /** For a second spelling, like "acha": how much rarer it is than the usual one. */
        var rarer = 0f
        /** The letters you press for it: "you'd" is typed "youd". */
        val keys = if (word.indexOf('\'') < 0) word else word.replace("'", "")
    }

    private var words: List<W> = emptyList()
    private val byEnds = HashMap<Int, ArrayList<W>>()
    private const val N = 28
    var freqWeight = 0.14f

    private var table = HashMap<String, W>()

    /** How Hindi the text around the cursor is, 0 to 1. Set before each correction. */
    @Volatile private var penE = 0f
    @Volatile private var penH = 1.01f
    @Volatile var hindi = 0.35f
        set(v) { field = v; penE = 0.9f * maxOf(0f, v - 0.4f); penH = 2.4f * (1 - v) * (1 - v) }

    private fun eff(w: W): Float = maxOf(if (w.fe > 0f) w.fe - penE else 0f, if (w.fh > 0f) w.fh - penH else 0f)
    /** How common the word is in this context, or null when it is not a word. */
    private fun f(w: String): Float? = table[w]?.let { eff(it) }
    fun entry(w: String): W? = table[w]
    fun context(w: W): Float = eff(w)
    /** Words of one length by first letter, commonest first. */
    fun ofLength(n: Int, first: Int): Array<W> = if (n in byKeys.indices) byKeys[n][first] else none
    private val none = emptyArray<W>()
    private var byKeys: Array<Array<Array<W>>> = emptyArray()
    private var byLen: Array<Array<W>> = emptyArray()
    private var common: Array<W> = emptyArray()
    /** Which word lists are loaded, e.g. "en" or "en+hi". */
    @Volatile var tag = ""

    val ready: Boolean get() = words.isNotEmpty()
    val size: Int get() = words.size
    private var rareLong: Map<Char, Array<W>> = emptyMap()
    private val slang: Set<String> by lazy { SLANG.split(' ').toHashSet() }
    fun isGuarded(w: String) = guarded(w)
    fun isSlang(w: String) = slang.contains(w)
    private fun guarded(w: String) = protect.contains(w) || slang.contains(w)

    /** Texting words the general word list lacks or ranks too low. */
    private const val SLANG = "lol lmao lmfao rofl omg omw idk ikr imo imho tbh ngl smh fr rn btw brb gtg ttyl wyd hbu wbu ily ty tysm np nvm jk irl fyi asap dm dms bff bae bro bruh sis fam lit lowkey highkey sus mid bet yolo fomo goat vibe vibes stan slay deadass bussin nocap ur u r y k kk okk okkk hmu tho thru gonna wanna gotta kinda sorta dunno lemme gimme ya yall y'all haha hahaha hehe lmk ofc pls plz thx wassup sup yep nope yup welp ugh hmm mhm aww ayy oof ig iirc afaik ok okay"

    /**
     * Lines of "word english hindi class". The first `lm` lines are the language model's own words, in its order.
     * Class "*" is a name, "=word" a spelling that shares another word's statistics. Returns the model's word numbers.
     */
    fun load(lines: Sequence<String>, tag: String = "en", lm: Int = 0): HashMap<String, Int> {
        val hi = tag != "en"
        val ids = HashMap<String, Int>(140000)
        val map = HashMap<String, W>(140000)
        val same = ArrayList<Pair<String, String>>()
        var k = 0
        for (line in lines) {
            val a = line.indexOf(' ')
            if (a <= 0) continue
            val word = line.substring(0, a)
            val b = line.indexOf(' ', a + 1)
            val c = if (b > 0) line.indexOf(' ', b + 1) else -1
            val fe = line.substring(a + 1, if (b > 0) b else line.length).toFloatOrNull() ?: continue
            val fh = if (b > 0) line.substring(b + 1, if (c > 0) c else line.length).toFloatOrNull() ?: 0f else 0f
            if (k < lm) ids[word] = k + 4
            else if (c > 0) { if (line[c + 1] == '*') ids[word] = Lm.NAME else same.add(word to line.substring(c + 2)) }
            k++
            if (fe <= 0f && !hi) continue
            map[word] = W(word, squeeze(word), fe, if (hi) fh else 0f)
        }
        for ((x, y) in same) ids[y]?.let { ids[x] = it; val p = map[x]; val q = map[y]; if (p != null && q != null) p.rarer = (q.freq - p.freq).coerceIn(0f, 3f) }
        for (x in SLANG.split(' ')) { val o = map[x]; if (o == null || o.fe < 4.6f) map[x] = W(x, squeeze(x), 4.6f, o?.fh ?: 0f) }
        val list = map.values.filter { it.letters.isNotEmpty() }.sortedByDescending { it.freq }
        val idx = HashMap<Int, ArrayList<W>>()
        for (w in list) {
            val l = w.letters
            if (l.length >= 2) idx.getOrPut((l[0] - 'a') * 26 + (l[l.length - 1] - 'a')) { ArrayList() }.add(w)
        }
        byEnds.clear()
        byEnds.putAll(idx)
        val plain = list.filter { it.word.all { ch -> ch in 'a'..'z' } }
        byLen = Array(20) { n -> plain.filter { it.word.length == n }.toTypedArray() }
        val typed = list.filter { it.keys.all { ch -> ch in 'a'..'z' } }
        val piles = Array(20) { Array(26) { ArrayList<W>() } }
        for (w in typed) if (w.keys.length in 1..19) piles[w.keys.length][w.keys[0] - 'a'].add(w)
        byKeys = Array(20) { n -> Array(26) { piles[n][it].toTypedArray() } }
        common = plain.filter { it.freq >= 4.4f && it.word.length in 5..15 }.toTypedArray()
        // Rarer long words, looked up by first letter: "configurable", "autocorrect".
        rareLong = plain.filter { it.freq >= 2.9f && it.freq < 4.4f && it.word.length in 7..16 }.groupBy { it.word[0] }.mapValues { it.value.toTypedArray() }
        table = map
        words = list
        this.tag = tag
        return ids
    }

    /** How common the rarer of two words is, judged in one language. "ke" and "board" do not belong together. */
    fun together(a: String, b: String): Float? {
        val x = table[a] ?: return null
        val y = table[b] ?: return null
        val e = if (x.fe > 0f && y.fe > 0f) minOf(x.fe, y.fe) - penE else 0f
        val h = if (x.fh > 0f && y.fh > 0f) minOf(x.fh, y.fh) - penH else 0f
        return maxOf(e, h).takeIf { it > 0f }
    }

    /** The letters a finger passes: doubles once, no apostrophe. */
    private fun squeeze(word: String): String {
        val sb = StringBuilder()
        for (ch in word) if (ch in 'a'..'z' && (sb.isEmpty() || sb[sb.length - 1] != ch)) sb.append(ch)
        return if (sb.length == word.length) word else sb.toString()
    }

    private const val HI_WORD = 2.4f

    /** True when the word can stand as typed: any English word, or a Hindi one that is common enough for this context. */
    fun valid(w: String): Boolean = table[w]?.let { it.fe > 0f || it.fh - penH >= HI_WORD } ?: false

    /**
     * How Hindi a piece of text is, from 0 to 1. Every word votes for the language it is commoner in, and nearer words count more.
     * `prior` is where the user usually sits.
     */
    fun hindiShare(text: String, prior: Float = 0.35f): Float {
        val ws = Regex("[a-z']+").findAll(text.lowercase()).map { it.value }.toList().takeLast(16)
        var sum = 0f
        for ((i, w) in ws.withIndex()) {
            val e = table[w] ?: continue
            val v = ((if (e.fh > 0f) e.fh else 2f) - (if (e.fe > 0f) e.fe else 2f)).coerceIn(-2.5f, 2.5f)
            sum += v * (0.6f + 0.4f * (i + 1) / ws.size)
        }
        val base = Math.log((prior / (1 - prior)).toDouble())
        return (1.0 / (1.0 + Math.exp(-(base + 0.55 * sum)))).toFloat().coerceIn(0.02f, 0.98f)
    }

    /** Which keys touch which, from the real layout: the middle row sits half a key in, the bottom row one and a half. */
    private val near: Array<BooleanArray> = run {
        val rows = listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f)
        val x = FloatArray(26); val r = IntArray(26)
        for ((ri, row) in rows.withIndex()) for ((i, ch) in row.first.withIndex()) { x[ch - 'a'] = row.second + i + 0.5f; r[ch - 'a'] = ri }
        Array(26) { a -> BooleanArray(26) { b -> a != b && Math.abs(r[a] - r[b]) <= 1 && Math.abs(x[a] - x[b]) <= 1.01f } }
    }
    fun adjacent(a: Char, b: Char): Boolean = a in 'a'..'z' && b in 'a'..'z' && near[a - 'a'][b - 'a']

    fun isVowel(c: Char) = c == 'a' || c == 'e' || c == 'i' || c == 'o' || c == 'u'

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

    fun freqOf(w: String): Float = f(w.lowercase()) ?: 0f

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
            if (c.freq < minF) break
            val cf = eff(c)
            if (cf < minF) continue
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
            val score = cf + subBonus - perExtraSlip * (slips - 1) + fingerWeight * sum + Pairs.bonus(prev, cw)
            if (best == null || score > best.score) best = Hit(cw, score, cf, slips)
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
    fun lettersWithin(w: String, c: String): Boolean {
        val n = IntArray(26)
        for (ch in c) if (ch in 'a'..'z') n[ch - 'a']++
        for (ch in w) { if (ch !in 'a'..'z' || --n[ch - 'a'] < 0) return false }
        return true
    }

    private val tripled = Regex("(.)\\1\\1+")

    fun correct(word: String, isKnown: (String) -> Boolean, prev: String? = null, taps: Taps? = null): String? =
        search(word, isKnown, prev, taps)?.takeIf { it != word.lowercase() }

    private fun search(word: String, isKnown: (String) -> Boolean, prev: String?, taps: Taps?): String? {
        val w = word.lowercase()
        if (w.length < 2 || w.length > 18 || !ready) return null
        if (w.any { it !in 'a'..'z' }) return null
        if (isKnown(w)) return null
        val tp = taps?.takeIf { it.xs.size == w.length && it.xs.none { x -> x.isNaN() } }
        val fw = if (valid(w)) f(w) else null
        if (fw != null) {
            // A real but rare word, typed with the fingers leaning on other keys: "fir" on the i/o border is "for".
            if (fw >= 4.4f || guarded(w)) return null
            // Two letters the wrong way round: "fo" is "of", "si" is "is".
            if (w.length == 2 && w[0] != w[1]) {
                val sw = "" + w[1] + w[0]
                if ((f(sw) ?: 0f) >= 6.3f && fw <= 4.2f) return sw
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
            return if (table.containsKey(two)) two else if (table.containsKey(one)) one else null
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
            val f = f(c) ?: return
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
                val lim = if (n <= 5) 5.0f else minF
                if (c.freq < lim) break
                if (eff(c) < lim) continue
                var slips = 0
                var ok = true
                for (i in 0 until n) {
                    val ch = c.word[i]
                    if (ch == w[i]) continue
                    if (!adjacent(ch, w[i]) || ++slips > maxSlips) { ok = false; break }
                }
                if (!ok || slips < 2) continue
                val score = eff(c) + 0.8f - 1.2f * (slips - 1) + Pairs.bonus(prev, c.word)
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
            // "frend": half of a vowel pair left out
            val pair = isVowel(ch) && ((i > 0 && isVowel(w[i - 1])) || (i < w.length && isVowel(w[i])))
            offer(w.substring(0, i) + ch + w.substring(i), if (dbl) 1.0f else if (pair) 0.35f else 0f, dbl)
        }

        // Two words run together: "ofthe", "thankyou". One-letter parts are rare, so they score lower.
        var split: String? = null
        var splitScore = 0f
        var splitMin = 5.0f
        for (i in 1 until w.length) {
            val a = w.substring(0, i)
            val b = w.substring(i)
            val both = together(a, b) ?: continue
            if ((a.length == 1 && a != "a" && a != "i") || (b.length == 1 && b != "a" && b != "i")) continue
            val sc = both - (if (a.length == 1 || b.length == 1) 1f else 0f)
            if (sc > splitScore) { splitScore = sc; split = "$a $b" }
        }
        // A thumb that hit c, v, b, n or m in place of the space bar: "hellonthere".
        for (i in 2 until w.length - 2) {
            if (w[i] !in "cvbnm") continue
            if (tp != null && tp.ys[i] < tp.cy[w[i] - 'a']) continue   // the tap was in the upper half of the key, away from space
            val fa = f(w.substring(0, i)) ?: continue
            val fb = f(w.substring(i + 1)) ?: continue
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
                if (c.freq - 0.8f <= s2) break                 // the cheapest possible match could not beat the best so far
                val cost = slipCost(w, c.word, 2.0f)
                if (cost > 2.0f) continue
                val score = eff(c) - 3.5f * cost + 0.6f * Pairs.bonus(prev, c.word)
                if (score > s2) { s2 = score; b2 = c.word }
            }
            // Rarer long words with the same first letter: "confograble" is "configurable".
            if (w.length >= 7) rareLong[w[0]]?.let { list ->
                for (c in list) {
                    val cost = slipCost(w, c.word, 2.0f)
                    if (cost > 2.0f) continue
                    val score = eff(c) - 3.5f * cost + 0.6f * Pairs.bonus(prev, c.word)
                    if (score > s2) { s2 = score; b2 = c.word }
                }
            }
            if (b2 != null) return b2
        }
        // Short words: only dropped or swapped letters count, so every typed letter must be in the fix: "shlud" is "should".
        if (w.length in 4..5) {
            for (c in common) {
                if (c.freq < 5.0f) break
                if (eff(c) < 5.0f) continue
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
                    val f = f(t.toString())
                    if (f != null && f > s4) { s4 = f; b4 = t.toString() }
                }
                t.setCharAt(i, w[i])
            }
            if (b4 != null) return b4
        }
        return null
    }

    /** Words never treated as slips: names. */
    @Volatile var protect: Set<String> = emptySet()

    /** Short words: only a neighbouring key or swapped letters, and only toward a common word. */
    private fun shortFix(w: String, fw: Float, prev: String?, taps: Taps?): String? {
        val tp = taps?.takeIf { it.xs.size == w.length }
        var best: String? = null
        var bestScore = 0f
        fun offer(c: String, bonus: Float) {
            val f = f(c) ?: return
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
            if ((f(c) ?: 0f) >= 5.2f) offer(c, 0.5f)
        }
        return if (best != null && bestScore >= 5.8f && bestScore >= fw + 2.8f) best else null
    }


    /** Most likely words starting with the prefix, ranked by frequency and by the word before. */
    fun complete(prefix: String, n: Int, prev: String? = null): List<String> {
        val p = prefix.lowercase()
        if (p.isEmpty()) return emptyList()
        val found = ArrayList<W>(24)
        for (w in words) {
            if (w.word.length > p.length && w.word.startsWith(p)) {
                found.add(w)
                if (found.size >= 40) break
            }
        }
        return found.sortedByDescending { eff(it) + 1.6f * Pairs.bonus(prev, it.word) }.take(n).map { it.word }
    }

    fun known(word: String): Boolean = table.containsKey(word.lowercase())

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
    fun decode(xs: FloatArray, ys: FloatArray, count: Int, cx: FloatArray, cy: FloatArray, keyW: Float, prev: String? = null): List<String> {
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
                val cost = sum / N / keyW + Math.abs(iLen - gLen) / keyW * 0.04f - freqWeight * eff(w)
                best.add(cost to w.word)
            }
        }
        val top = best.sortedBy { it.first }
        // The words before decide between paths that look alike: "in the" and "in thr".
        val pick = if (prev == null) top else top.take(24).map { (c, w) -> c - 0.16f * Pairs.bonus(prev, w) to w }.sortedBy { it.first }
        return pick.map { it.second }.distinct().take(3)
    }
}
