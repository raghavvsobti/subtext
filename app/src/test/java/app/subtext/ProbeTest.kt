package app.subtext
class ProbeTest {
    @org.junit.Test fun yourSentence() {
        TestWords.load()
        val out = Live.type("Cor wxample finger should haveb worked here properlu and here iz no autocorrect happening easiy")
        println("PROBE " + out)
        org.junit.Assert.assertEquals("For example finger should have worked here properly and here is no autocorrect happening easily", out)
        val keep = "ok lol ngl fr rn tbh smh wyd ig bro bruh hmm ur u yaar bhai hn tk acha mast sake fins".split(" ")
        val changed = keep.filter { Glide.correct(it, { false }) != null }
        org.junit.Assert.assertTrue("$changed", changed.isEmpty())
        for ((typed, want) in listOf("for the sake of" to "for the sake of", "the fins are" to "the fins are", "dud you see" to "did you see", "required go be" to "required to be"))
            org.junit.Assert.assertEquals(want, Live.type(typed))
    }
}

/** What the keyboard does while you type: each word is checked at space, then the word before it gets a second look. */
object Live {
    fun type(text: String, env: Fixer.Env = Fixer.Env()): String {
        var sofar = ""
        for (w in text.split(' ')) {
            val head = if (sofar.isEmpty()) "" else "$sofar "
            sofar = head + (Fixer.plan(w, head, env, null).fix ?: w)
            Fixer.back(sofar, env)?.let { (old, new) -> sofar = sofar.removeSuffix(old) + new }
        }
        return sofar
    }
}
