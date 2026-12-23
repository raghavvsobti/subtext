package app.subtext

/** Offline conversation starters. Free: they use no tokens. [slots] mark parts to fill in. */
object Starters {
    class Pack(val name: String, val lines: List<String>)

    val packs = listOf(
        Pack("Dating", listOf(
            "Settle a debate for me: pineapple on pizza, red flag or green flag?",
            "Your profile has me curious. What's the story behind [detail]?",
            "What's the best thing you've eaten this week?",
            "I'm planning my weekend. Sell me on your favorite spot in the city.",
            "Two truths and a lie. You go first.",
            "What's something you're weirdly good at?",
            "Rate your week out of 10. I'm at a solid 7.",
            "Coffee or tea? Choose carefully, this decides everything.",
            "What's on your playlist right now that you'd never admit to?",
            "If we skipped the small talk, what would you want to talk about?",
            "Most spontaneous thing you've ever done. Go.",
            "Be honest, are you a planner or a let's-see-what-happens person?"
        )),
        Pack("Sincere", listOf(
            "I've been thinking about what you said about [topic]. What got you into it?",
            "Genuine question: what's something you're looking forward to these days?",
            "You seem like someone with good taste in books. Any recommendation?",
            "What's a small thing that made your week better?",
            "I'd love to hear your take on [topic]. You always see it from an interesting angle.",
            "What are you working on lately that you're excited about?",
            "If you had a free Saturday with no plans, how would you spend it?",
            "I hope your day treated you well. What was the best part of it?"
        )),
        Pack("Friends", listOf(
            "Random question: best thing that happened to you this week?",
            "Just thought of you. How's everything going?",
            "We need a plan. Free this weekend?",
            "Send me the last photo in your camera roll. No context.",
            "Okay I need your opinion on something.",
            "Long time no talk. What did I miss?",
            "Saw this and thought of you: [link]",
            "Dinner this week? My treat if you pick the place.",
            "Rank your week: chaotic, chill, or both?",
            "Remember [memory]? I still laugh about it."
        )),
        Pack("Group", listOf(
            "Who's free this weekend? I'm planning something.",
            "Poll: best place for dinner Friday. Go.",
            "Hot take time. I'll start: [take]",
            "We haven't all met up in ages. Dates that work for everyone?",
            "Everyone share one good thing from this week.",
            "Movie night at mine? Vote on the film."
        )),
        Pack("Work", listOf(
            "Hi [name], hope your week is going well. Quick question about [topic].",
            "Thanks for [thing]. It helped a lot.",
            "Do you have 15 minutes this week to talk about [topic]?",
            "Following up on [topic]. Any update on your side?",
            "Great meeting you at [event]. Would love to stay in touch.",
            "I'd value your take on [topic] when you have a minute.",
            "Congrats on [news]. Well deserved.",
            "I came across [thing] and thought it might help with [project]."
        )),
        Pack("Family", listOf(
            "Hey, just checking in. How are you feeling today?",
            "Thinking of you. How's everyone at home?",
            "When are you free for a call this week?",
            "Made [dish] today and thought of you. What's your secret?",
            "Any plans this weekend? Let's get together.",
            "Miss you. Tell me something good from your week."
        )),
        Pack("Revive", listOf(
            "Okay, I owe you a reply. How did [thing] go?",
            "This reminded me of you, so I'm back. How have you been?",
            "Plot twist: I'm alive. What's new with you?",
            "Still thinking about [last topic]. Did you ever [follow-up]?",
            "Random, but I hope your week's been good. What's new?",
            "Quick update from my side: [news]. Your turn."
        )),
        Pack("Make up", listOf(
            "Hey. I've been thinking about what happened. Can we talk?",
            "I'm sorry for how I handled things. You matter more than being right.",
            "I miss talking to you. Can we reset?",
            "I hear you, and I want to understand. When are you free?",
            "No pressure to reply. I just wanted you to know I'm sorry."
        ))
    )

    /** The pack that fits the active mode and app. */
    fun forMode(mode: Mode, pkg: String?): Int {
        val name = when (mode) {
            Mode.RIZZ -> "Dating"
            Mode.SINCERE -> "Sincere"
            Mode.FRIEND, Mode.ROAST -> "Friends"
            Mode.WORK, Mode.CLOSER -> "Work"
            Mode.FAMILY -> "Family"
            Mode.REVIVE -> "Revive"
            Mode.PEACE -> "Make up"
            else -> if (Mode.hintFor(pkg).contains("dating")) "Dating" else if (Mode.hintFor(pkg).contains("work")) "Work" else "Friends"
        }
        return packs.indexOfFirst { it.name == name }.coerceAtLeast(0)
    }
}
