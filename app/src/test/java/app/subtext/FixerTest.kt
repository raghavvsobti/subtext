package app.subtext

/** The same code path the keyboard runs at space and at four dots. */
class FixerTest {
    init {
        TestWords.load()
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
            "I met Priya and Kiran at Dubai mall, kya scene hai yaar" to "I met Priya and Kiran at Dubai Mall, kya scene hai yaar",
            // Real words that are the wrong ones.
            "Subtext should be smart enough to know what was required go be sent" to "Subtext should be smart enough to know what was required to be sent",
            "i am going yo the office now" to "I am going to the office now",
            "can you sent me the file" to "can you send me the file",
            "please let me now when you reach" to "please let me know when you reach",
            // Names, places and things.
            "i live in dubai marina with rahul and priya sharma" to "I live in Dubai Marina with Rahul and Priya Sharma",
            "flying from new delhi to london on friday, then abu dhabi" to "flying from New Delhi to London on Friday, then Abu Dhabi",
            "send it on whatsapp or instagram, not my iphone" to "send it on WhatsApp or Instagram, not my iPhone",
            "will asha come or will asha patel come" to "will asha come or will Asha Patel come",
            "the rose in may will mark the day" to "the rose in may will mark the day",
            // Hindi in English letters.
            "yaar mujhe nhi pata tha ki tum aaj aa rahe ho" to "yaar mujhe nhi pata tha ki tum aaj aa rahe ho",
            "mummy ne khana bana diya hai jaldi ghar aao" to "mummy ne khana bana diya hai jaldi ghar aao",
            "kal subha gurgaon jaana hai sharma ji ke saath" to "kal subha Gurgaon jaana hai Sharma ji ke saath",
            "mujhe lagta hau ki wo nahi aayega" to "mujhe lagta hai ki wo nahi aayega",
            "chhoti si baat thi" to "chhoti si baat thi"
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
