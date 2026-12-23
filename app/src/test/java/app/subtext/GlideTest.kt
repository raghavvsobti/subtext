package app.subtext

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.Random

class GlideTest {
    private val cx = FloatArray(26)
    private val cy = FloatArray(26)
    private val keyW = 100f
    private val keyH = 140f

    init {
        val rows = listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f)
        for ((r, row) in rows.withIndex()) for ((i, ch) in row.first.withIndex()) {
            cx[ch - 'a'] = (row.second + i + 0.5f) * keyW
            cy[ch - 'a'] = (r + 0.5f) * keyH
        }
        if (!Glide.ready) Glide.load(File("src/main/assets/words.txt").readLines().asSequence())
    }

    /** A sloppy human-like swipe: noisy key hits, rounded corners, jitter. */
    private fun swipe(word: String, rnd: Random, noise: Float): Pair<FloatArray, FloatArray> {
        val letters = word.filter { it in 'a'..'z' }.fold("") { a, c -> if (a.isNotEmpty() && a.last() == c) a else a + c }
        val px = letters.map { cx[it - 'a'] + rnd.nextGaussian().toFloat() * noise * keyW }
        val py = letters.map { cy[it - 'a'] + rnd.nextGaussian().toFloat() * noise * keyW }
        val dx = ArrayList<Float>(); val dy = ArrayList<Float>()
        for (i in 0 until px.size - 1) {
            val steps = maxOf(2, (Math.hypot((px[i + 1] - px[i]).toDouble(), (py[i + 1] - py[i]).toDouble()) / (keyW * 0.15)).toInt())
            for (s in 0 until steps) { dx.add(px[i] + (px[i + 1] - px[i]) * s / steps); dy.add(py[i] + (py[i + 1] - py[i]) * s / steps) }
        }
        dx.add(px.last()); dy.add(py.last())
        val n = dx.size
        val ox = FloatArray(n); val oy = FloatArray(n)
        for (i in 0 until n) {
            var sx = 0f; var sy = 0f; var c = 0
            for (j in maxOf(0, i - 3)..minOf(n - 1, i + 3)) { sx += dx[j]; sy += dy[j]; c++ }
            ox[i] = sx / c + rnd.nextGaussian().toFloat() * 3f
            oy[i] = sy / c + rnd.nextGaussian().toFloat() * 3f
        }
        return ox to oy
    }

    private fun accuracy(weight: Float, noise: Float): Pair<Double, Double> {
        Glide.freqWeight = weight
        val rnd = Random(7)
        val words = File("src/main/assets/words.txt").readLines().take(4000).map { it.substringBefore(' ') }
            .filter { w -> w.filter { it in 'a'..'z' }.toSet().size >= 2 }
        var top1 = 0; var top3 = 0
        for (w in words) {
            val (xs, ys) = swipe(w, rnd, noise)
            val res = Glide.decode(xs, ys, xs.size, cx, cy, keyW)
            if (res.firstOrNull() == w) top1++
            if (res.contains(w)) top3++
        }
        return top1.toDouble() / words.size to top3.toDouble() / words.size
    }

    @Test fun decodesSloppySwipes() {
        val w = Glide.freqWeight
        val (neat1, neat3) = accuracy(w, 0.15f)
        val (messy1, messy3) = accuracy(w, 0.3f)
        println("GLIDE neat top1=%.3f top3=%.3f messy top1=%.3f top3=%.3f".format(neat1, neat3, messy1, messy3))
        assertTrue(neat1 > 0.88 && neat3 > 0.96)
        assertTrue(messy1 > 0.75 && messy3 > 0.9)
    }

    @Test fun completes() {
        assertEquals("the", Glide.complete("th", 3).first())
        assertTrue(Glide.known("hello"))
    }
}

class SpellTest {
    init {
        Glide.load(Hinglish.lines() + java.io.File("src/main/assets/words.txt").readLines().asSequence(), "en+hi")
    }

    @org.junit.Test fun fixesSlipsAndLeavesHinglishAlone() {
        val none: (String) -> Boolean = { false }
        val out = StringBuilder()
        for ((typo, want) in listOf("taht" to "that", "hrllo" to "hello", "tommorow" to null, "becuase" to "because", "frend" to "friend",
            "nahu" to "nahi", "kyuki" to null, "tumne" to null, "karunga" to null, "bohot" to null, "accha" to null, "khelenge" to null,
            "hello" to null, "zyada" to null, "thoda" to null, "wrold" to "world", "mujhe" to null, "samjha" to null)) {
            val got = Glide.correct(typo, none)
            out.append("$typo>$got ")
            if (want != null) org.junit.Assert.assertEquals(typo, want, got)
            else if (Glide.known(typo)) org.junit.Assert.assertNull(typo, got)
        }
        println("SPELL $out")
        val more = StringBuilder()
        for ((typo, want) in listOf("inthe" to "in the", "andthe" to "and the", "tommorow" to "tomorrow",
            "neccesary" to "necessary", "definitly" to "definitely", "beautifull" to "beautiful", "acheived" to "achieved",
            "seperately" to "separately", "sooo" to null, "yesss" to null, "bhaiii" to null)) {
            val got = Glide.correct(typo, none)
            more.append("$typo>$got ")
            org.junit.Assert.assertEquals(typo, want, got)
        }
        println("SPELL2 $more")
        org.junit.Assert.assertEquals("of the", AutoFix.fix("ofthe"))
        org.junit.Assert.assertEquals("Thank you", AutoFix.fix("Thankyou"))
        org.junit.Assert.assertEquals("I am", AutoFix.fix("iam"))
        org.junit.Assert.assertNull(Glide.correct("zzyzx", none))
        org.junit.Assert.assertNull(Glide.correct("myword", { it == "myword" }))
        org.junit.Assert.assertTrue(Glide.complete("nah", 3).contains("nahi"))
    }
}

class PricingTest {
    @org.junit.Test fun prices() {
        org.junit.Assert.assertEquals(0.10 to 0.50, Pricing.builtIn("claude-haiku-5-5"))
        org.junit.Assert.assertEquals(0.10 to 0.40, Pricing.builtIn("gemini-2.5-flash-lite"))
        org.junit.Assert.assertEquals(0.30 to 2.50, Pricing.builtIn("gemini-2.5-flash"))
        org.junit.Assert.assertEquals(0.25 to 1.50, Pricing.builtIn("gemini-3.1-flash-lite-preview"))
        org.junit.Assert.assertEquals(0.20 to 0.50, Pricing.builtIn("grok-4-fast-non-reasoning"))
        org.junit.Assert.assertNull(Pricing.builtIn("mystery-model"))
        org.junit.Assert.assertEquals(1.5 to 7.0, Pricing.parse("$1.5, 7"))
        val c = Pricing.cost(0.10 to 0.50, 1100, 300)
        println("PRICE haiku reply=" + Pricing.money(c, false) + " aed=" + Pricing.money(c, true) + " x1000=" + Pricing.money(c * 1000, false))
        org.junit.Assert.assertEquals(0.00026, c, 1e-9)
    }
}

class ExportTest {
    private fun l(w: Who, t: String) = Line(w, t)
    @org.junit.Test fun mergesScreens() {
        val acc = listOf(l(Who.THEM, "c"), l(Who.ME, "d"), l(Who.THEM, "e"))
        val older = listOf(l(Who.THEM, "a"), l(Who.ME, "b"), l(Who.THEM, "c"), l(Who.ME, "d"))
        org.junit.Assert.assertEquals(listOf("a", "b", "c", "d", "e"), ChatParse.merge(older, acc).map { it.text })
        org.junit.Assert.assertEquals(listOf("x", "c", "d", "e"), ChatParse.merge(listOf(l(Who.ME, "x")), acc).map { it.text })
        val out = ChatParse.export(Parsed("Sara", ChatParse.merge(older, acc)), "WhatsApp", "Help me.")
        println("EXPORT\n$out")
        org.junit.Assert.assertTrue(out.contains("Chat with Sara on WhatsApp, last 5 messages") && out.contains("Me: b") && out.contains("Sara: e"))
    }
}

class OtpTest {
    @org.junit.Test fun findsCodes() {
        val cases = listOf(
            "482913 is your verification code for Careem" to "482913",
            "Your OTP for txn of AED 1,250.00 at AMAZON is 5521. Do not share." to "5521",
            "G-123456 is your Google verification code." to "123456",
            "Use 123 456 to verify your Instagram account." to "123456",
            "Your Uber code: 7284" to "7284",
            "رمز التحقق الخاص بك هو 638201" to "638201",
            "आपका OTP 4521 है" to "4521",
            "Dear customer, card x4321 used for AED 50.00. OTP 993120 valid 5 min" to "993120",
            "Your card ending 4321 was charged AED 50" to null,
            "Meeting at 10:30 tomorrow, room 2045" to null,
            "Call me at 0501234567" to null
        )
        for ((msg, want) in cases) org.junit.Assert.assertEquals(msg, want, Otp.find(msg))
        org.junit.Assert.assertEquals("Your code is ••••••", Otp.mask("Your code is 482913"))
        Otp.post("111222", "Messages", System.currentTimeMillis())
        org.junit.Assert.assertEquals("111222", Otp.fresh()?.code)
        Otp.markUsed("111222")
        org.junit.Assert.assertNull(Otp.fresh())
        Otp.post("111222", "Messages", System.currentTimeMillis())
        org.junit.Assert.assertNull(Otp.fresh())
    }
}

class SmartTest {
    private val cx = FloatArray(26)
    private val cy = FloatArray(26)
    init {
        val rows = listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f)
        for ((r, row) in rows.withIndex()) for ((i, ch) in row.first.withIndex()) {
            cx[ch - 'a'] = (row.second + i + 0.5f) * 100f; cy[ch - 'a'] = (r + 0.5f) * 140f
        }
        if (Glide.tag != "en+hi") Glide.load(Hinglish.lines() + java.io.File("src/main/assets/words.txt").readLines().asSequence(), "en+hi")
        if (!Pairs.ready) Pairs.load(java.io.File("src/main/assets/pairs.txt").readLines().asSequence())
    }

    /** Taps for each typed letter. `lean` moves a tap toward another key, as a hurried thumb does. */
    private fun taps(typed: String, lean: Map<Int, Char> = emptyMap()): Glide.Taps {
        val xs = FloatArray(typed.length); val ys = FloatArray(typed.length)
        for ((i, ch) in typed.withIndex()) {
            val to = lean[i]
            xs[i] = if (to == null) cx[ch - 'a'] else (cx[ch - 'a'] * 0.45f + cx[to - 'a'] * 0.55f)
            ys[i] = if (to == null) cy[ch - 'a'] else (cy[ch - 'a'] * 0.45f + cy[to - 'a'] * 0.55f)
        }
        return Glide.Taps(xs, ys, cx, cy, 100f)
    }

    @org.junit.Test fun fingerPositionDecides() {
        val none: (String) -> Boolean = { false }
        // Two missed keys, both taps on the border: only the finger positions reveal "hello".
        val a = Glide.correct("hrlli", none, null, null)
        val b = Glide.correct("hrlli", none, null, taps("hrlli", mapOf(1 to 'e', 4 to 'o')))
        println("SMART hrlli plain=$a taps=$b")
        org.junit.Assert.assertEquals("hello", b)
    }

    @org.junit.Test fun contextHelps() {
        org.junit.Assert.assertEquals("than", Pairs.confusedFor("more", "then"))
        org.junit.Assert.assertEquals("there", Pairs.confusedFor("is", "their"))
        org.junit.Assert.assertEquals("it's", Pairs.confusedFor("think", "its"))
        org.junit.Assert.assertNull(Pairs.confusedFor("over", "their"))
        org.junit.Assert.assertNull(Pairs.confusedFor("and", "their"))
        org.junit.Assert.assertEquals("you", Glide.complete("yo", 3, "thank").first())
        val p = Pairs.predict("i'm", 3)
        println("SMART predict i'm=$p  how=${Pairs.predict("how", 3)}  thank=${Pairs.predict("thank", 3)}")
        org.junit.Assert.assertTrue(p.contains("not"))
        Pairs.learn("wanna", "grab"); Pairs.learn("wanna", "grab")
        org.junit.Assert.assertEquals("grab", Pairs.predict("wanna", 3).first())
    }
}
