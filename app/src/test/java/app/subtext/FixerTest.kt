package app.subtext

/** The same code path the keyboard runs at space and at four dots. */
class FixerTest {
    init {
        Glide.load(Hinglish.lines() + java.io.File("src/main/assets/words.txt").readLines().asSequence(), "en+hi")
        Glide.protect = Hinglish.lines().map { it.substringBefore(' ') }.toHashSet()
        if (!Pairs.ready) Pairs.load(java.io.File("src/main/assets/pairs.txt").readLines().asSequence())
    }
    private fun eq(want: String, got: String) = org.junit.Assert.assertEquals(want, got)

    @org.junit.Test fun wholeMessage() {
        val env = Fixer.Env()
        for ((typed, want) in listOf(
            "i shlud definately recieve teh mesage tommorow" to "I should definitely receive the message tomorrow",
            "Cor wxample this iz a tset of teh keybord" to "For example this is a test of the keyboard",
            "Improve the user experiencc and make it even bettee" to "Improve the user experience and make it even better",
            "it should work for the full sneyenxe properly" to "it should work for the full sentence properly",
            "four dots always says no yypos found" to "four dots always says no typos found",
            "this is more then enough, i think its fine" to "this is more than enough, I think it's fine",
            "plese chek https://exmple.com and email me at raghv@gmail.com or @raghv 2moro" to "please check https://exmple.com and email me at raghv@gmail.com or @raghv 2moro",
            "I met Priya and Kiran at Dubai mall, kya scene hai yaar" to "I met Priya and Kiran at Dubai mall, kya scene hai yaar"
        )) {
            val r = Fixer.text(typed, env)
            println("FIXALL $typed\n    -> ${r.text}   [${r.changes.size} of ${r.checked}]")
            eq(want, r.text)
        }
    }

    @org.junit.Test fun keepList() {
        // Words on the keep list stay, and the result names them so the keyboard can offer to fix them.
        val env = Fixer.Env(count = { if (it == "helo" || it == "wrld") 100 else 0 })
        val r = Fixer.text("helo wrld this is a tset", env)
        eq("helo wrld this is a test", r.text)
        org.junit.Assert.assertEquals(listOf("helo", "wrld"), r.kept)
        eq("hello world this is a test", Fixer.text("helo wrld this is a tset", Fixer.Env()).text)
        org.junit.Assert.assertNull(Fixer.plan("helo", "", env, null).fix)
        eq("hello", Fixer.plan("helo", "", env, null, true).fix!!)
    }
}
