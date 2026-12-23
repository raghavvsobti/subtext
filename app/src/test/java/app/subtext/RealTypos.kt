package app.subtext

/** Real typos, many taken from the owner's own messages. Checked the way a phone reports them: with a tap for every letter. */
class RealTypos {
    private val cx = FloatArray(26)
    private val cy = FloatArray(26)
    init {
        val rows = listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f)
        for ((r, row) in rows.withIndex()) for ((i, ch) in row.first.withIndex()) {
            cx[ch - 'a'] = (row.second + i + 0.5f) * 100f; cy[ch - 'a'] = (r + 0.5f) * 128f
        }
        Glide.load(Hinglish.lines() + java.io.File("src/main/assets/words.txt").readLines().asSequence(), "en+hi")
        Glide.protect = Hinglish.lines().map { it.substringBefore(' ') }.toHashSet()
        if (!Pairs.ready) Pairs.load(java.io.File("src/main/assets/pairs.txt").readLines().asSequence())
    }
    /** Taps dead on the centre of each typed key: the hardest case, since nothing hints at the neighbour. */
    private fun centre(w: String) = Glide.Taps(FloatArray(w.length) { cx[w[it] - 'a'] }, FloatArray(w.length) { cy[w[it] - 'a'] }, cx, cy, 100f)

    companion object {
        val PAIRS = ("amswer:answer experiece:experience keboard:keyboard imprive:improve texr:text featire:feature muxh:much pastw:paste " +
            "autmatically:automatically covenience:convenience confograble:configurable worling:working " +
            "properlu:properly trn:turn uppedcase:uppercase shlud:should autocorrevt:autocorrect autocorret:autocorrect intruction:instruction " +
            "messagez:messages haveb:have wxample:example autocoorect:autocorrect autocorretion:autocorrection coorect:correct abiut:about " +
            "becuase:because teh:the waht:what thnks:thanks tommorow:tomorrow definately:definitely recieve:receive freind:friend wierd:weird " +
            "untill:until somthing:something realy:really beleive:believe accross:across occured:occurred seperate:separate " +
            "adress:address calender:calendar goverment:government enviroment:environment wich:which thier:their hapen:happen probaly:probably " +
            "diffrent:different intresting:interesting togther:together peple:people frist:first abotu:about knwo:know jsut:just liek:like " +
            "shoud:should woudl:would coudl:could alwyas:always becasue:because tonite:tonight plese:please sory:sorry mesage:message " +
            "tomorow:tomorrow yesturday:yesterday wendsday:wednesday febuary:february restarant:restaurant adn:and hte:the taht:that " +
            "nto:not yuo:you wiht:with fo:of ot:to si:is whta:what dont:don't cant:can't im:I'm ive:I've " +
            "automaticaly:automatically sugestion:suggestion keybord:keyboard scren:screen buton:button mesages:messages " +
            "optoin:option featrue:feature pasword:password acount:account recieved:received helo:hello thnk:think " +
            "wrk:work tody:today mornig:morning nigth:night  hapy:happy lukc:luck").split(" ").filter { it.contains(":") }.map { it.split(":") }
    }

    private fun fix(w: String, taps: Glide.Taps?): String = AutoFix.fix(w) ?: Glide.correct(w, { false }, null, taps) ?: w

    @org.junit.Test fun report() {
        var plainOk = 0; var tapOk = 0
        val missPlain = ArrayList<String>(); val missTap = ArrayList<String>()
        for ((typo, want) in PAIRS) {
            val a = fix(typo, null); val b = fix(typo, centre(typo))
            if (a == want) plainOk++ else missPlain.add("$typo>$a")
            if (b == want) tapOk++ else missTap.add("$typo>$b")
        }
        println("REAL ${PAIRS.size} typos. Fixed without taps: $plainOk. Fixed as a phone reports them: $tapOk")
        println("REAL missed on phone: $missTap")
        println("REAL missed without taps: $missPlain")
        org.junit.Assert.assertTrue(tapOk >= PAIRS.size * 0.88)
        // Names and deliberate words must stay as typed.
        val keep = "rahul priya kiran gopal javed saeed bilal shivani raghav sumit dubai biryani yaar acha lol ok gif wifi emoji app selfie screenshot autocorrect ngl bro pls thx hmm".split(" ")
        val changed = keep.mapNotNull { w -> Glide.correct(w, { false }, null, centre(w))?.let { "$w>$it" } }
        println("REAL names and slang changed: $changed")
        org.junit.Assert.assertTrue("$changed", changed.isEmpty())
    }
}

class DictTest {
    @org.junit.Test fun dictionary() {
        Glide.load(Hinglish.lines() + java.io.File("src/main/assets/words.txt").readLines().asSequence(), "en+hi")
        org.junit.Assert.assertTrue(Glide.size > 70000)
        for (w in "autocorrect uppercase configurable screenshot hello should selection keyboard priya shivani nahi".split(" ")) org.junit.Assert.assertTrue(w, Glide.known(w))
        for (w in "recieved definately thier somthing accross hte adn".split(" ")) org.junit.Assert.assertFalse(w, Glide.known(w))
    }
}
