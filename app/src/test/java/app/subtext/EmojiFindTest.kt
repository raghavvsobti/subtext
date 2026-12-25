package app.subtext

import java.io.File
import org.junit.Assert.*

class EmojiFindTest {
    init { if (!EmojiFind.ready) File("src/main/assets/emoji_words.txt").useLines { EmojiFind.load(it) } }

    private fun top(q: String, vararg want: String, within: Int = 5) {
        val got = EmojiFind.find(q)
        println("EMOJI $q: " + got.take(14).joinToString(" ") + "  (${got.size})")
        for (w in want) assertTrue("$q should offer $w early, got ${got.take(within)}", got.take(within).any { it.replace("\uFE0F", "") == w.replace("\uFE0F", "") })
    }

    @org.junit.Test fun findsWhatYouAsked() {
        top("hand", "✋", within = 14); top("stars", "⭐", "🌟"); top("birthday", "🎂"); top("boat", "⛵", within = 8)
        top("heart", "❤️", within = 14); top("fire", "🔥"); top("cat", "🐱", within = 10); top("car", "🚗"); top("india", "🇮🇳"); top("pizza", "🍕")
        top("red heart", "❤️", within = 1); top("thumbs up", "👍", within = 1); top("laugh", "😂"); top("money", "💰", within = 6); top("uae", "🇦🇪", within = 3)
        top("party", "🎉", "🥳"); top("cry", "😭", "😢"); top("dance", "💃"); top("coffee", "☕", within = 3); top("gym", "💪"); top("love", "❤️", "😍", within = 12)
        top("sun", "☀️", within = 8); top("house", "🏠", within = 4); top("dog", "🐶", within = 8); top("hbd", "🎂"); top("congrats", "🎉")
    }

    @org.junit.Test fun forgivesTypos() {
        top("birtbday", "🎂"); top("brthday", "🎂"); top("boaf", "⛵", within = 8); top("hesrt", "❤️", within = 14); top("elepahnt", "🐘"); top("piza", "🍕"); top("coffe", "☕"); top("aeroplane", "✈️", within = 8)
    }

    @org.junit.Test fun knowsHinglish() {
        top("dil", "❤️", within = 14); top("janamdin", "🎂"); top("chai", "🍵", within = 6); top("haath", "✋", within = 14); top("naav", "⛵", within = 8); top("phool", "🌹", "🌸", within = 12); top("baarish", "🌧️", within = 8); top("namaste", "🙏"); top("gussa", "😡", "😠")
    }

    @org.junit.Test fun prefixesWorkAndNonsenseFindsNothing() {
        top("birth", "🎂"); top("eleph", "🐘")
        assertTrue(EmojiFind.find("").isEmpty())
        assertTrue(EmojiFind.find("qqqqxxzz").isEmpty())
        val t0 = System.nanoTime(); repeat(20) { EmojiFind.find("birtbday") }
        println("EMOJI time %.1f ms".format((System.nanoTime() - t0) / 20e6))
    }
}
