package app.subtext

import java.util.Random

/** Simulates a hurried thumb: every tap lands near its key with Gaussian scatter, plus a few swaps, drops and doubles. */
class TypingSim {
    private val keyW = 100f
    private val rowH = 140f
    private val rows = listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f)
    private val cx = FloatArray(26)
    private val cy = FloatArray(26)

    init {
        for ((r, row) in rows.withIndex()) for ((i, ch) in row.first.withIndex()) {
            cx[ch - 'a'] = (row.second + i + 0.5f) * keyW; cy[ch - 'a'] = (r + 0.5f) * rowH
        }
        Glide.load(Hinglish.lines() + java.io.File("src/main/assets/words.txt").readLines().asSequence(), "en+hi")
        Glide.protect = Hinglish.lines().map { it.substringBefore(' ') }.toHashSet()
        if (!Pairs.ready) Pairs.load(java.io.File("src/main/assets/pairs.txt").readLines().asSequence())
    }

    private fun keyAt(x: Float, y: Float): Char {
        val r = (y / rowH).toInt().coerceIn(0, 2)
        val (letters, off) = rows[r]
        val i = Math.floor(((x / keyW) - off).toDouble()).toInt().coerceIn(0, letters.length - 1)
        return letters[i]
    }

    class Typed(val text: String, val xs: FloatArray, val ys: FloatArray)

    private fun type(word: String, rnd: Random, sigma: Float): Typed {
        var target = word
        val roll = rnd.nextFloat()
        if (word.length >= 4) {
            val i = 1 + rnd.nextInt(word.length - 2)
            target = when {
                roll < 0.015f -> word.substring(0, i) + word[i + 1] + word[i] + word.substring(i + 2)
                roll < 0.03f -> word.removeRange(i, i + 1)
                roll < 0.04f -> word.substring(0, i) + word[i] + word.substring(i)
                else -> word
            }
        }
        val xs = FloatArray(target.length); val ys = FloatArray(target.length)
        val sb = StringBuilder()
        for ((i, ch) in target.withIndex()) {
            xs[i] = cx[ch - 'a'] + rnd.nextGaussian().toFloat() * sigma * keyW
            ys[i] = cy[ch - 'a'] + rnd.nextGaussian().toFloat() * sigma * keyW
            sb.append(keyAt(xs[i], ys[i]))
        }
        return Typed(sb.toString(), xs, ys)
    }

    fun run(sigma: Float, n: Int, useTaps: Boolean): String {
        val rnd = Random(11)
        val words = java.io.File("src/main/assets/words.txt").readLines().map { it.split(' ') }
            .filter { p -> p[0].length >= 2 && p[0].all { it in 'a'..'z' } }
        val cum = DoubleArray(words.size)
        var acc = 0.0
        for ((i, p) in words.withIndex()) { acc += Math.pow(10.0, p[1].toDouble()); cum[i] = acc }
        var raw = 0; var after = 0; var falseFix = 0; var realWord = 0; var realFixed = 0; var fixed = 0; var wrongFix = 0
        val t0 = System.nanoTime()
        for (k in 0 until n) {
            val x = rnd.nextDouble() * acc
            var lo = 0; var hi = cum.size - 1
            while (lo < hi) { val m = (lo + hi) / 2; if (cum[m] < x) lo = m + 1 else hi = m }
            val want = words[lo][0]
            val t = type(want, rnd, sigma)
            val taps = if (useTaps) Glide.Taps(t.xs, t.ys, cx, cy, keyW) else null
            val fix = Glide.correct(t.text, { false }, null, taps)
            val out = fix ?: t.text
            if (t.text != want) {
                raw++
                if (Glide.known(t.text)) { realWord++; if (out == want) realFixed++ }
                if (out == want) fixed++ else if (fix != null) wrongFix++
            } else if (fix != null) { falseFix++; println("SIM false-fix: ${t.text} > $fix") }
            if (out != want) after++
        }
        val ms = (System.nanoTime() - t0) / 1e6 / n
        return "sigma=$sigma taps=$useTaps words=$n typos=%.1f%% left-after=%.1f%% fixed=%.0f%% wrong-fix=%d false-fix=%d real-word-typos=%d (fixed %d) %.2fms/word"
            .format(100.0 * raw / n, 100.0 * after / n, 100.0 * fixed / maxOf(1, raw), wrongFix, falseFix, realWord, realFixed, ms)
    }

    /** Rare real words typed cleanly must stay as typed. */
    fun rareKept(sigma: Float): String {
        val rnd = Random(5)
        val rare = java.io.File("src/main/assets/words.txt").readLines().map { it.split(' ') }
            .filter { p -> p[1].toFloat() < 4.4f && p[0].length in 2..9 && p[0].all { it in 'a'..'z' } }.map { it[0] }.shuffled(rnd).take(4000)
        var clean = 0; var changed = 0
        for (w in rare) {
            val t = type(w, rnd, sigma)
            if (t.text != w) continue
            clean++
            if (Glide.correct(t.text, { false }, null, Glide.Taps(t.xs, t.ys, cx, cy, keyW)) != null) changed++
        }
        return "rare words typed cleanly: $clean, wrongly changed: $changed (%.2f%%)".format(100.0 * changed / maxOf(1, clean))
    }

    private fun num(x: String, k: String) = Regex("$k=?:? ?([0-9.]+)").find(x)!!.groupValues[1].toFloat()

    @org.junit.Test fun report() {
        for (s in listOf(0.22f, 0.30f)) {
            val plain = run(s, 8000, false); val taps = run(s, 8000, true); val rare = rareKept(s)
            println("SIM $plain"); println("SIM $taps"); println("SIM   $rare")
            org.junit.Assert.assertTrue(num(taps, "fixed") >= 75f)
            org.junit.Assert.assertTrue(num(taps, "left-after") < num(plain, "left-after"))
            org.junit.Assert.assertTrue(num(taps, "false-fix") <= 3f)
            org.junit.Assert.assertTrue(num(rare, "changed") <= 8f)
        }
        val t0 = System.nanoTime()
        for (i in 0 until 200) Glide.correct("internatiomalyx", { false })
        println("SIM long-unknown-word %.2f ms each".format((System.nanoTime() - t0) / 1e6 / 200))
        val none: (String) -> Boolean = { false }
        org.junit.Assert.assertEquals("hello", Glide.correct("helllo", none))
        org.junit.Assert.assertNull(Glide.correct("sooo", none))
        org.junit.Assert.assertEquals("hello there", Glide.correct("hellonthere", none))
        org.junit.Assert.assertEquals("see you", Glide.correct("seebyou", none))
    }
}
