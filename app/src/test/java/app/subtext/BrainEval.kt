package app.subtext

import java.io.File
import java.util.Random

/** Measures autocorrect on text the model never saw. Needs the held-out files, so it is skipped elsewhere. */
class BrainEval {
    private val dir = File("/home/claude/train")
    private val word = Regex("[A-Za-z']+")
    private val adj = HashMap<Char, List<Char>>()
    init {
        TestWords.load()
        val rows = listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f)
        val pos = HashMap<Char, Pair<Float, Int>>()
        for ((r, row) in rows.withIndex()) for ((i, c) in row.first.withIndex()) pos[c] = (row.second + i) to r
        for (a in pos.keys) adj[a] = pos.keys.filter { it != a && Math.abs(pos[a]!!.second - pos[it]!!.second) <= 1 && Math.abs(pos[a]!!.first - pos[it]!!.first) <= 1.01f }
    }
    private fun norm(s: String) = word.findAll(s.lowercase()).joinToString(" ") { it.value.replace("'", "") }
    private fun lines(f: String, n: Int, off: Int) = File(dir, f).readLines().drop(off).filter { val c = word.findAll(it).count(); c in 4..18 && it.none { ch -> ch.code in 128..0x2000 } && !it.contains("[") && it.count { ch -> ch.isUpperCase() } < 8 }.take(n)

    private fun slip(w: String, rnd: Random): String {
        val i = rnd.nextInt(w.length)
        return when (rnd.nextInt(10)) {
            in 0..5 -> w.substring(0, i) + adj[w[i]]!!.let { it[rnd.nextInt(it.size)] } + w.substring(i + 1)
            in 6..7 -> if (i + 1 < w.length) w.substring(0, i) + w[i + 1] + w[i] + w.substring(i + 2) else w
            8 -> if (w.length > 2) w.removeRange(i, i + 1) else w
            else -> w.substring(0, i) + w[i] + w.substring(i)
        }
    }

    @org.junit.Test fun measure() {
        if (!File(dir, "held_en.txt").exists()) return
        val env = Fixer.Env()
        System.getenv("TUNE")?.split(",")?.map { it.toFloat() }?.let { Sense.scale = it[0]; Sense.hindiExtra = it[1]; Sense.longExtra = it[2] }
        val show = System.getenv("SHOW") != null
        val off = (System.getenv("OFF") ?: "0").toInt()
        for ((name, f) in listOf("English" to "held_en.txt", "Hinglish" to "held_hi.txt")) {
            val ls = lines(f, (System.getenv("N") ?: "300").toInt(), off)
            var words = 0; var changed = 0; val log = ArrayList<String>()
            val t0 = System.nanoTime()
            for (l in ls) {
                val a = norm(l).split(' '); val r = Fixer.text(l.lowercase(), env).text; val b = norm(r).split(' ')
                words += a.size
                if (a != b) { val d = if (a.size == b.size) a.indices.filter { a[it] != b[it] }.map { a[it] + ">" + b[it] } else listOf(l.lowercase() + " ==> " + r); changed += d.size; log.addAll(d) }
            }
            val ms = (System.nanoTime() - t0) / 1e6 / ls.size
            println("EVAL $name clean: $words words, changed $changed (%.2f%%) %.1f ms a message".format(100.0 * changed / words, ms))
            if (show) println("EVAL   " + log.shuffled(Random(3)).take(120))
            for (kind in listOf("non-word", "real-word")) {
                val rnd = Random(7); var n = 0; var ok = 0; var left = 0; val miss = ArrayList<String>()
                for (l in ls) {
                    val low = l.lowercase()
                    val ms2 = word.findAll(low).toList()
                    for (attempt in 0 until 12) {
                        val m = ms2[rnd.nextInt(ms2.size)]
                        if (m.value.length < 2 || m.value.any { it !in 'a'..'z' } || !Glide.known(m.value)) continue
                        val s = slip(m.value, rnd)
                        if (s == m.value || Glide.known(s) != (kind == "real-word")) continue
                        val bad = low.replaceRange(m.range, s)
                        val out = norm(Fixer.text(bad, env).text)
                        n++
                        if (out == norm(Fixer.text(low, env).text) || out == norm(low)) ok++ else { if (out.contains(s)) left++; miss.add("${m.value}/$s in \"$out\"") }
                        break
                    }
                }
                println("EVAL $name $kind slips: $n, repaired $ok (%.1f%%), left as typed $left, wrong %d".format(100.0 * ok / n, n - ok - left))
                if (show) println("EVAL   " + miss.shuffled(Random(3)).take(40).joinToString("\n         "))
            }
        }
        // Capitals: lower-case the text, and see which capitals come back.
        var tp = 0; var fp = 0; var fn = 0; val f1 = HashMap<String, Int>(); val f2 = HashMap<String, Int>()
        for (l in lines("held_en.txt", 8000, off)) {
            val r = Fixer.text(l.lowercase(), env).text
            val a = word.findAll(l).toList(); val b = word.findAll(r).toList()
            if (a.size != b.size) continue
            for (i in 1 until a.size) {
                val x = a[i].value; val y = b[i].value
                if (x.length < 2 || x.lowercase() != y.lowercase() || x.startsWith("I'")) continue
                val prev = l.substring(0, a[i].range.first).trimEnd()
                if (prev.last() !in 'a'..'z' && prev.last() !in 'A'..'Z' && prev.last() != ',') continue
                val cx = x[0].isUpperCase(); val cy = y[0].isUpperCase()
                if (cx && cy) tp++ else if (cy) { fp++; f1.merge(y, 1, Int::plus) } else if (cx) { fn++; f2.merge(x, 1, Int::plus) }
            }
        }
        println("EVAL capitals: right $tp, wrong $fp, missed $fn (precision %.1f%%, recall %.1f%%)".format(100.0 * tp / maxOf(1, tp + fp), 100.0 * tp / maxOf(1, tp + fn)))
        if (show) { println("EVAL   wrong " + f1.entries.sortedByDescending { it.value }.take(60)); println("EVAL   missed " + f2.entries.sortedByDescending { it.value }.take(120)) }
    }
}
