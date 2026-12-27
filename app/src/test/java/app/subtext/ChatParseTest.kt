package app.subtext

import org.junit.Assert.*
import org.junit.Test

class ChatParseTest {
    private val w = 1080
    private val h = 2400
    private fun n(t: String, l: Int, top: Int, r: Int, ed: Boolean = false) = TextNode(t, l, top, r, top + 60, ed)

    @Test fun bubbleChat() {
        val nodes = listOf(
            n("Sara", 180, 120, 400),
            n("online", 180, 180, 300),
            n("Today", 480, 400, 600),
            n("hey you free friday?", 40, 500, 520),
            n("10:41 PM", 400, 560, 520),
            n("depends who is asking", 560, 700, 1040),
            n("10:42", 950, 760, 1040),
            n("someone with good taste in food", 40, 900, 760),
            n("Message", 150, 1500, 800, ed = true),
            n("q", 20, 1700, 100)
        )
        val p = ChatParse.parse(nodes, w, h)
        assertEquals("Sara", p.title)
        assertEquals(listOf(Who.THEM, Who.ME, Who.THEM), p.lines.map { it.who })
        assertTrue(p.sided)
        assertTrue(p.transcript().startsWith("THEM: hey you free friday?"))
        assertFalse(p.transcript().contains("10:4"))
    }

    @Test fun flatChatHasNoSides() {
        val nodes = listOf(n("general", 100, 100, 300), n("ship it today", 150, 600, 700), n("on it", 150, 700, 400))
        val p = ChatParse.parse(nodes, w, h)
        assertFalse(p.sided)
        assertTrue(p.transcript().startsWith("MSG:"))
    }

    @Test fun pastedText() {
        val p = ChatParse.fromText("TITLE: Omar\nTHEM: yo\nME: sup\nrandom line")
        assertEquals("Omar", p.title)
        assertEquals(3, p.lines.size)
        assertEquals(Who.ME, p.lines[1].who)
    }

    @Test fun blocklist() {
        assertTrue(ChatParse.blocked("com.bigbank.mobile"))
        assertTrue(ChatParse.blocked("com.x8bit.bitwarden"))
        for (p in listOf("com.axis.mobile", "com.sbi.lotusintouch", "com.snapwork.hdfc", "net.one97.paytm", "com.phonepe.app", "in.org.npci.upiapp")) assertTrue(p, ChatParse.blocked(p))
        for (p in listOf("com.whatsapp.w4b", "com.instagram.android", "com.bumble.app", "com.google.android.apps.messaging", "com.Slack", "com.linkedin.android")) assertFalse(p, ChatParse.blocked(p))
        assertFalse(ChatParse.blocked("com.whatsapp"))
        assertFalse(ChatParse.blocked("org.telegram.messenger"))
    }

    @Test fun promptAndJson() {
        val o = Prompts.Opts(Mode.RIZZ, 4, "com.tinder", "", "", 0, 0, "")
        val s = Prompts.replySystem(o, false, emptyList(), null)
        assertTrue(s.contains("Rizz") && s.contains("4/5") && s.contains("bold move"))
        assertTrue(Prompts.replySystem(o, true, emptyList(), null).contains("opening messages"))
        assertEquals("object", Prompts.replySchema().getString("type"))
        assertTrue(Prompts.starterSystem(o, true).contains("5 conversation starters"))
        assertTrue(Starters.packs.all { it.lines.size >= 5 })
        assertEquals("Dating", Starters.packs[Starters.forMode(Mode.AUTO, "com.tinder.app")].name)
        println("PROMPT chars reply=" + s.length + " schema=" + Prompts.replySchema().toString().length)
    }
}
