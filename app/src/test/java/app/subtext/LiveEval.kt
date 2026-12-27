package app.subtext

import java.io.File
import java.util.Random

/**
 * Types whole messages the way a hurried thumb does, one word at a time through the same steps the keyboard takes,
 * and counts the words that end up wrong. Needs the held-out files, so it is skipped elsewhere.
 */
class LiveEval {
    private val dir = File("/home/claude/train")
    private val kw = 100f; private val rh = 128f
    private val rows = listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f)
    private val cx = FloatArray(26); private val cy = FloatArray(26)
    init {
        for ((r, row) in rows.withIndex()) for ((i, ch) in row.first.withIndex()) { cx[ch - 'a'] = (row.second + i + 0.5f) * kw; cy[ch - 'a'] = (r + 0.5f) * rh }
        TestWords.load()
    }
    private fun key(x: Float, y: Float): Char { val r = (y / rh).toInt().coerceIn(0, 2); val (l, o) = rows[r]; return l[Math.floor((x / kw - o).toDouble()).toInt().coerceIn(0, l.length - 1)] }
    private fun norm(s: String) = s.lowercase().replace("'", "")

    private fun press(w: String, rnd: Random, sigma: Float): Pair<String, Glide.Taps> {
        var t = w
        val roll = rnd.nextFloat()
        if (w.length >= 3) {
            val i = rnd.nextInt(w.length - 1)
            t = when { roll < 0.012f -> w.substring(0, i) + w[i + 1] + w[i] + w.substring(i + 2); roll < 0.03f -> w.removeRange(i + 1, i + 2); roll < 0.038f -> w.substring(0, i) + w[i] + w.substring(i); else -> w }
        }
        val xs = FloatArray(t.length); val ys = FloatArray(t.length); val sb = StringBuilder()
        for ((i, c) in t.withIndex()) { xs[i] = cx[c - 'a'] + rnd.nextGaussian().toFloat() * sigma * kw; ys[i] = cy[c - 'a'] + rnd.nextGaussian().toFloat() * sigma * kw; sb.append(key(xs[i], ys[i])) }
        return sb.toString() to Glide.Taps(xs, ys, cx, cy, kw)
    }

    @org.junit.Test fun live() {
        if (!File(dir, "held_hi.txt").exists()) return
        val tune = System.getenv("TUNE") ?: return run()
        for (t in tune.split(";")) {
            for (kv in t.trim().split(" ")) { val (k, v) = kv.split("="); val x = v.toFloat(); when (k) { "spread" -> Touch.spread = x; "missed" -> Touch.missed = x; "extra" -> Touch.extra = x; "swapped" -> Touch.swapped = x
                "unknown" -> Touch.unknown = x; "margin" -> Touch.margin = x; "mix" -> Touch.mix = x; "name" -> Touch.nameMargin = x; "trust" -> Touch.trust = x; "rare" -> Touch.selfRare = x; "strain" -> Touch.maxStrain = x; "leap" -> Touch.leap = x; "side" -> Touch.side = x; "back" -> Fixer.backMargin = x } }
            println("LIVE == $t"); run()
        }
    }

    /** Chat Hinglish as people type it. Must hold on every build, no training files needed. */
    @org.junit.Test fun chatHinglish() {
        val env = Fixer.Env(hindi = 0.6f)
        fun type(t: String): String { Fixer.reset(); return Live.type(t, env) }
        for (s in listOf("bhai kal aa rha h kya", "nhi yr mujhe nhi jana", "mai ghr pohoch k call krta hu", "kitne baje pahuchta hai tu", "gaadi me petrol dalwana hai", "shaadi me kya pehnogi tum", "acha sun ek baat btani thi", "kb tk aayega tu"))
            org.junit.Assert.assertEquals(s, type(s))
        for ((typed, want) in listOf("kya kar raha gai" to "kya kar raha hai", "mujhe nahi psta" to "mujhe nahi pata", "tum kahs ho" to "tum kaha ho", "kal milte hsi" to "kal milte hai", "khana khs liya kya" to "khana kha liya kya"))
            org.junit.Assert.assertEquals(want, type(typed))
    }

    private fun run() {
        val sigma = (System.getenv("SIGMA") ?: "0.27").toFloat()
        val n = (System.getenv("N") ?: "300").toInt(); val off = (System.getenv("OFF") ?: "0").toInt()
        val show = System.getenv("SHOW") != null
        for (f in listOf("chat_hi.txt", "chat2_hi.txt", "held_hi.txt", "real_hi.txt", "held_en.txt")) {
            if (!File(dir, f).exists()) continue
            val prior = if (f == "held_en.txt") 0.2f else 0.6f
            val env = Fixer.Env(hindi = prior)
            var ls = File(dir, f).readLines().drop(if (f.startsWith("chat")) 0 else off).map { l -> Regex("[a-z']+").findAll(l.lowercase()).map { norm(it.value) }.filter { it.isNotEmpty() }.toList() }.filter { it.size in 3..18 }.take(n)
            if (ls.size < 200) ls = (0 until 10).flatMap { ls }
            val rnd = Random(5)
            var words = 0; var typos = 0; var left = 0; var broke = 0; var fixed = 0; var strip = 0
            val fail = HashMap<String, Int>(); val hurt = HashMap<String, Int>()
            val t0 = System.nanoTime()
            for (l in ls) {
                var sofar = ""
                val typed = ArrayList<String>(); val out = ArrayList<String>()
                for (w in l) {
                    val (s, taps) = press(w, rnd, sigma)
                    typed.add(s)
                    val head = if (sofar.isEmpty()) "" else "$sofar "
                    val r = Fixer.plan(s, head, env, taps).fix ?: s
                    sofar = head + r; out.add(r)
                    Fixer.back(sofar, env)?.let { (o, nw) -> sofar = sofar.removeSuffix(o) + nw; if (out.size > 1) out[out.size - 2] = nw.substringBeforeLast(' ') }
                }
                for (i in l.indices) {
                    words++
                    val o = norm(out[i]); val good = o == l[i]
                    if (typed[i] != l[i]) { typos++; if (good) fixed++ else { left++; fail.merge("${l[i]}: ${typed[i]}>${if (o == typed[i]) "=" else o}", 1, Int::plus) } }
                    else if (!good) { broke++; hurt.merge("${l[i]}>$o", 1, Int::plus) }
                }
            }
            val ms = (System.nanoTime() - t0) / 1e6 / words
            println("LIVE $f: $words words, typos %.1f%%, fixed %.1f%% of them, good words broken %.2f%%, wrong at the end %.2f%%, %.2f ms/word".format(100.0 * typos / words, 100.0 * fixed / typos, 100.0 * broke / (words - typos), 100.0 * (left + broke) / words, ms))
            if (show) {
                println("LIVE   broke " + hurt.entries.sortedByDescending { it.value }.take(70))
                println("LIVE   failed " + fail.entries.shuffled(Random(2)).take(110).map { it.key })
            }
        }
    }
}
