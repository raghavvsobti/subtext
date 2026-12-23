package app.subtext
class ProbeTest {
    @org.junit.Test fun yourSentence() {
        Glide.load(Hinglish.lines() + java.io.File("src/main/assets/words.txt").readLines().asSequence(), "en+hi")
        Glide.protect = Hinglish.lines().map { it.substringBefore(' ') }.toHashSet()
        if (!Pairs.ready) Pairs.load(java.io.File("src/main/assets/pairs.txt").readLines().asSequence())
        // Simulate the keyboard: fix each word at space, then give the word before a second look.
        val ws = "Cor wxample finger should haveb worked here properlu and here iz no autocorrect happening easiy".split(" ")
        val out = ArrayList<String>()
        for (w in ws) {
            val prev = out.lastOrNull()?.lowercase()
            var r = Glide.correct(w, { false }, prev) ?: w
            if (w[0].isUpperCase()) r = r.replaceFirstChar { it.uppercase() }
            out.add(r)
            if (out.size >= 2) {
                val w1 = out[out.size - 2]
                Glide.retro(out.getOrNull(out.size - 3)?.lowercase(), w1, r)?.let { f -> out[out.size - 2] = if (w1[0].isUpperCase()) f.replaceFirstChar { it.uppercase() } else f }
            }
        }
        println("PROBE " + out.joinToString(" "))
        org.junit.Assert.assertEquals("For example finger should have worked here properly and here is no autocorrect happening easily", out.joinToString(" "))
        val keep = "ok lol ngl fr rn tbh smh wyd ig bro bruh hmm ur u yaar bhai hn tk acha mast sake fins".split(" ")
        val changed = keep.filter { Glide.correct(it, { false }) != null }
        org.junit.Assert.assertTrue("$changed", changed.isEmpty())
        val pairs = listOf("for the sake of" to null, "the fins are" to null, "dud you see" to "did", "cor real" to null, "lash night" to null)
        for ((phrase, want) in pairs) {
            val t = phrase.split(" ")
            val i = if (t.size == 4) 2 else if (t.size == 3 && t[0] == "the") 1 else 0
            val got = Glide.retro(if (i > 0) t[i - 1] else null, t[i], t[i + 1])
            println("PROBE retro '$phrase' -> $got")
            if (want == null) org.junit.Assert.assertNull(phrase, got) else org.junit.Assert.assertEquals(phrase, want, got)
        }
    }
}
