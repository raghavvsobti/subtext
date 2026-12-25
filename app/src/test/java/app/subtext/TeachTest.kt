package app.subtext

import org.junit.Assert.*

class TeachTest {
    init { TestWords.load() }

    @org.junit.Test fun learnsNamesWordsAndPairs() {
        val r = Teach.read("met Zubinka at the padelo club. Zubinka loves padelo, call her on 0501234567 or see https://x.com/abc")
        assertEquals(listOf("Zubinka"), r.names)
        assertEquals(listOf("padelo"), r.words)
        assertTrue(r.pairs.contains("met" to "zubinka"))
        assertTrue(r.pairs.none { it.first.contains("http") || it.second.contains("http") })
        assertEquals(listOf("skibidix"), Teach.read("skibidix").words)
    }

    @org.junit.Test fun learnedNamesGetTheirCapital() {
        Proper.setMine(mapOf("zubinka" to "Zubinka"))
        assertEquals("ask Zubinka to come", Fixer.text("ask zubinka to come", Fixer.Env()).text)
        Proper.setMine(emptyMap())
        assertEquals("i live in dubai".replace("i live", "I live"), Fixer.text("i live in dubai", Fixer.Env(names = false)).text)
    }

    @org.junit.Test fun liveTyping() {
        for ((a, b) in listOf(
            "i met rahul in mumbai" to "I met Rahul in Mumbai",
            "yaar kal dubai jaana hai" to "yaar kal Dubai jaana hai",
            "it was required go be sent today" to "it was required to be sent today",
            "mera naam raghav hai" to "mera naam Raghav hai",
            "kya kar rahe ho aaj" to "kya kar rahe ho aaj",
            "thik hai kal milte hain" to "thik hai kal milte hain"
        )) assertEquals(b, Live.type(a))
    }

    @org.junit.Test fun theTourShowsWhatTheFixerDoes() {
        assertEquals(FIXED, Fixer.text(TYPO, Fixer.Env()).text)
        assertEquals("I'm going to Dubai", Fixer.text("im going yo dubai", Fixer.Env()).text)
    }
}
