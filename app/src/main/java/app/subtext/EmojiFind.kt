package app.subtext

/** Finds emoji by word: "boat", "birthday", "stars". Forgives typos and knows common Hindi words in English letters. */
object EmojiFind {
    private class E(val emoji: String, val name: List<String>, val tags: List<String>, val more: List<String>)

    @Volatile private var all: List<E> = emptyList()
    val ready get() = all.isNotEmpty()

    /** Lines of "emoji, tab, name words, tab, tags, tab, more words". `ok` drops emoji this phone has no picture for. */
    fun load(lines: Sequence<String>, ok: (String) -> Boolean = { true }) {
        val every = lines.mapNotNull { l -> l.split('\t').takeIf { it.size >= 4 }?.let { p -> E(p[0], words(p[1]), words(p[2]), words(p[3])) } }.toList()
        val drawn = every.filter { ok(it.emoji) }
        // A phone that claims to draw almost none is not answering the question, so show them all.
        all = if (drawn.size >= 100) drawn else every
    }

    private fun words(s: String) = s.split(' ').filter { it.isNotEmpty() }.map { stem(it) }

    /** "stars" and "star", "parties" and "party", "waving" and "wave" are one word here. */
    private fun stem(w: String): String = when {
        w.length > 4 && w.endsWith("ies") -> w.dropLast(3) + "y"
        w.length > 4 && (w.endsWith("ches") || w.endsWith("shes") || w.endsWith("xes") || w.endsWith("sses")) -> w.dropLast(2)
        w.length > 3 && w.endsWith("s") && !w.endsWith("ss") && !w.endsWith("us") -> w.dropLast(1)
        else -> w
    }

    /** What people reach for first when several emoji share a word. */
    private val popular = ("😂 ❤️ 😍 🤣 😊 🙏 😭 😘 👍 😅 👏 😁 🔥 💔 💖 😢 🤔 😆 🙄 💪 😉 👌 🤗 💜 😔 😎 😇 🌹 🤦 🎉 💞 ✌️ ✨ 🤷 😱 😌 🌸 🙌 😋 💗 💚 😏 💛 🙂 💓 🤩 😄 😀 🖤 😃 💯 🙈 👇 🎶 😒 🤭 ❣️ 😜 💋 👀 😪 😑 💥 🙋 😞 😩 😡 🤪 👊 🥳 😥 🤤 👉 💃 😳 ✋ 😚 😝 😴 🌟 😬 🙃 🍀 🌷 😻 😓 ⭐ ✅ 🌈 😈 🤘 💦 ✔️ 😣 🏃 💐 ☹️ 🎊 💘 😠 ☝️ 😕 🌺 🎂 🌻 😐 🖕 💕 🙊 😹 🗣️ 💫 💀 👑 🎵 🤞 😛 🔴 😤 🌼 😫 ⚽ 🤙 ☕ 🏆 🤫 👈 😮 🙆 🍻 🍃 🐶 💁 😲 🌿 🧡 🎁 ⚡ 🌞 🎈 ❌ ✊ 👋 😰 🤨 😶 🤝 🚶 💰 🍓 💢 🚗 🏠 ✈️ 🐱 🎬 📚 ⛵ 🚢 🍕 🍔 🍺 🎓 📷 ☀️ 🌙 ☔ ❄️ 💡 📌 📍 📞 ⏰ 💻 🇮🇳 🇦🇪")
        .split(' ').withIndex().associate { (i, e) -> e to 14 - i / 15 }

    private val hindi: Map<String, String> = ("dil=heart pyaar=love pyar=love ishq=love mohabbat=love haath=hand hath=hand haat=hand taali=clap tali=clap aankh=eye aankhen=eye ankh=eye " +
        "janamdin=birthday janmdin=birthday shaadi=wedding shadi=wedding dulhan=bride khana=food khaana=food roti=bread chai=tea chaay=tea paani=water pani=water doodh=milk daaru=beer sharab=wine mithai=candy aam=mango seb=apple kela=banana " +
        "suraj=sun sooraj=sun chand=moon chaand=moon tara=star taare=star tare=star sitara=star aag=fire baarish=rain barish=rain badal=cloud bijli=lightning barf=snow phool=flower phul=flower gulab=rose ped=tree " +
        "gussa=angry rona=cry ro=cry hasna=laugh hansi=laugh hasi=laugh khush=happy khushi=happy dukhi=sad udaas=sad neend=sleep sona=gold darr=scared dar=scared sharam=shy pagal=crazy bimar=sick bimaar=sick " +
        "gaadi=car gadi=car naav=boat nav=boat jahaz=ship jahaaz=ship hawai=airplane rail=train cycle=bicycle ghar=house makaan=house mandir=temple masjid=mosque school=school kitab=book kitaab=book paisa=money paise=money tohfa=gift " +
        "kutta=dog billi=cat sher=lion haathi=elephant hathi=elephant bandar=monkey ghoda=horse gaay=cow gai=cow murga=rooster machli=fish saap=snake saanp=snake titli=butterfly chidiya=bird mor=peacock ullu=owl " +
        "namaste=pray namaskar=pray dua=pray pooja=pray puja=pray diwali=lamp diya=lamp patakha=fireworks patakhe=fireworks rakhi=ribbon holi=color eid=moon baccha=baby bacha=baby ladka=boy ladki=girl aadmi=man aurat=woman raja=king rani=queen " +
        "gaana=music gana=music naach=dance nach=dance khel=game jeet=trophy ghadi=watch samay=clock chashma=glasses joota=shoe jute=shoe kapde=shirt chabi=key tala=lock dawai=pill bandook=gun bhoot=ghost jadu=magic taj=crown sahi=check galat=cross theek=ok " +
        // English words people use that the emoji lists leave out.
        "congrats=party congratulations=party bday=birthday hbd=birthday lol=laugh lmao=laugh haha=laugh hehe=laugh gm=sun gn=moon thx=pray thanks=pray thankyou=pray plz=pray please=pray cab=taxi flight=airplane plane=airplane cheers=beer salary=money rich=money gym=muscle workout=muscle mic=microphone tv=television xmas=christmas cop=police movie=film cinema=film mobile=phone cell=phone laptop=computer")
        .split(' ').associate { it.substringBefore('=') to it.substringAfter('=') }

    /** The emoji a plain word means first. */
    private val lead: Map<String, String> = ("car=🚗 boat=⛵ heart=❤️ star=⭐ hand=✋ sun=☀️ moon=🌙 flower=🌸 tea=🍵 birth=🎂 birthday=🎂 cat=🐱 dog=🐶 house=🏠 home=🏠 ship=🚢 fire=🔥 love=❤️ fish=🐟 bird=🐦 tree=🌳 " +
        "phone=📱 book=📖 food=🍽️ water=💧 rain=🌧️ cloud=☁️ snow=❄️ money=💰 gift=🎁 music=🎵 king=👑 clock=⏰ ball=⚽ cake=🍰 baby=👶 man=👨 woman=👩 boy=👦 girl=👧 eye=👀 train=🚆 bus=🚌 bike=🚲 bicycle=🚲 airplane=✈️ " +
        "sad=😢 happy=😊 angry=😡 laugh=😂 cry=😭 kiss=😘 sleep=😴 sick=🤒 cool=😎 scared=😱 wink=😉 shy=☺️ think=🤔 pray=🙏 clap=👏 ok=👌 yes=✅ no=❌ check=✅ cross=❌ wave=👋 punch=👊 muscle=💪 party=🎉 beer=🍺 coffee=☕ " +
        "wine=🍷 apple=🍎 lion=🦁 monkey=🐵 horse=🐴 cow=🐮 pig=🐷 snake=🐍 rose=🌹 key=🔑 lock=🔒 crown=👑 trophy=🏆 camera=📷 laptop=💻 gun=🔫 ghost=👻 lamp=🪔 hug=🤗 wedding=💒 fireworks=🎆 hundred=💯")
        .split(' ').associate { stem(it.substringBefore('=')) to it.substringAfter('=') }

    /** How well one typed word matches one emoji. 0 means it does not. */
    private fun match(e: E, q: String): Int = when {
        q in e.name -> 100 - 4 * e.name.indexOf(q) - 2 * e.name.size
        q in e.tags -> 78
        q in e.more -> 62
        q.length >= 2 && e.name.any { it.startsWith(q) } -> 52
        q.length >= 2 && e.tags.any { it.startsWith(q) } -> 42
        q.length >= 3 && e.more.any { it.startsWith(q) } -> 32
        else -> 0
    }

    private fun score(e: E, q: List<String>, m: (E, String) -> Int): Int {
        var s = 0
        for (w in q) { val x = m(e, w); if (x == 0) return 0; s += x }
        return s / q.size + (popular[e.emoji] ?: 0)
    }

    fun find(query: String, max: Int = 60): List<String> {
        val raw = Regex("[a-z0-9]+").findAll(query.lowercase().replace("'", "")).map { it.value }.toList()
        val q = raw.filter { it !in filler }.ifEmpty { raw }.map { stem(hindi[it] ?: it) }
        if (q.isEmpty()) return emptyList()
        fun run(m: (E, String) -> Int) = all.mapIndexed { i, e -> Triple(score(e, q, m), i, e.emoji) }.filter { it.first > 0 }
            .sortedWith(compareByDescending<Triple<Int, Int, String>> { it.first }.thenBy { it.second }).take(max).map { it.third }
        fun first(words: List<String>, r: List<String>): List<String> {
            val l = (if (words.size == 1) lead[words[0]] else null) ?: return r
            return if (all.any { it.emoji == l }) (listOf(l) + r.filter { it != l }).take(max) else r
        }
        val exact = run(::match)
        if (exact.isNotEmpty()) return first(q, exact)
        // Nothing matched as typed, so read it as a typo: "birtbday" is "birthday".
        val fixed = q.map { w -> if (w.length < 3) w else nearest(w) ?: w }
        if (fixed != q) {
            val r = run { e, w -> match(e, fixed[q.indexOf(w)]) }
            if (r.isNotEmpty()) return first(fixed, r)
        }
        // Still nothing for all the words together: any one of them will do.
        if (q.size > 1) return q.flatMap { w -> find(w, 20) }.distinct().take(max)
        return emptyList()
    }

    private val filler = "emoji emojis the a an of with and for my some".split(' ').toHashSet()

    private val vocabulary: Map<String, Int> by lazy {
        val c = HashMap<String, Int>()
        for (e in all) { for (w in e.name) c[w] = (c[w] ?: 0) + 3; for (w in e.tags) c[w] = (c[w] ?: 0) + 2; for (w in e.more) c[w] = (c[w] ?: 0) + 1 }
        for (w in hindi.keys) c.putIfAbsent(w, 2)
        c
    }

    private fun nearest(w: String): String? {
        val limit = if (w.length <= 4) 1 else 2
        var best: String? = null
        var bestScore = Float.MAX_VALUE
        for ((v, n) in vocabulary) {
            if (Math.abs(v.length - w.length) > limit || v.length < 3) continue
            val d = distance(w, v, limit)
            if (d > limit) continue
            // A wrong first letter is rare. Commoner words win ties.
            val s = d + (if (v[0] != w[0]) 0.7f else 0f) - minOf(0.5f, n / 60f)
            if (s < bestScore) { bestScore = s; best = v }
        }
        return best?.let { stem(hindi[it] ?: it) }
    }

    /** Edit distance where swapping two neighbours counts once. Neighbouring keys count a little less. */
    private fun distance(a: String, b: String, limit: Int): Float {
        var p2 = FloatArray(b.length + 1)
        var p = FloatArray(b.length + 1) { it.toFloat() }
        for (i in 1..a.length) {
            val c = FloatArray(b.length + 1)
            c[0] = i.toFloat()
            var low = c[0]
            for (j in 1..b.length) {
                val x = a[i - 1]; val y = b[j - 1]
                val sub = if (x == y) 0f else if (x in 'a'..'z' && y in 'a'..'z' && Glide.adjacent(x, y)) 0.8f else 1f
                c[j] = minOf(p[j] + 1, c[j - 1] + 1, p[j - 1] + sub)
                if (i > 1 && j > 1 && x == b[j - 2] && a[i - 2] == y) c[j] = minOf(c[j], p2[j - 2] + 0.9f)
                low = minOf(low, c[j])
            }
            if (low > limit) return low
            p2 = p; p = c
        }
        return p[b.length]
    }
}
