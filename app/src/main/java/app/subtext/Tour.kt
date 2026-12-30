package app.subtext

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView

/**
 * The welcome tour of a first install. It shows what Subtext does, sets the theme and the key size on a keyboard
 * you type on right there, and turns the keyboard on. Every choice is saved the moment it is made.
 */
@SuppressLint("ViewConstructor")
class Tour(private val a: MainActivity, private val finished: (openAi: Boolean) -> Unit) : LinearLayout(a) {
    companion object {
        const val PAGES = 9
        const val THEME = 3
        const val SIZE = 4
        const val TURN_ON = 5
        const val ACCESS = 6
        /** Key heights to choose from. The slider covers what lies between. */
        val sizes = listOf("Small" to 40, "Standard" to 46, "Tall" to 52, "Extra tall" to 58)

        /** True on a fresh install, or when the tour was left halfway. An update never starts it. */
        fun due(a: MainActivity): Boolean = when (Store.num(a, "tour", 0)) {
            0 -> try { a.packageManager.getPackageInfo(a.packageName, 0).let { it.firstInstallTime == it.lastUpdateTime } } catch (e: Exception) { false }
            1 -> true
            else -> false
        }
    }

    private val pink = 0xFFFF5C8A.toInt()
    private val violet = 0xFFA78BFA.toInt()
    private val ink = 0xFF0D0F13.toInt()
    private val surface = 0xFF171A21.toInt()
    private val raised = 0xFF222630.toInt()
    private val line = 0xFF2A2F3A.toInt()
    private val dim = 0xFFA3AAB7.toInt()
    private val ok = 0xFF34D399.toInt()

    private var page = Store.num(a, "tour_page", 0).coerceIn(0, PAGES - 1)
    private val typed = StringBuilder()
    private var typedLabel: TextView? = null
    private var shift = 0
    private var keys: KeysView? = null
    private var board: LinearLayout? = null

    private val top = LinearLayout(a).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(18), dp(12), dp(6)); minimumHeight = dp(68) }
    private val body = LinearLayout(a).apply { orientation = VERTICAL; setPadding(dp(20), dp(10), dp(20), dp(14)) }
    private val scroll = ScrollView(a).apply { isVerticalScrollBarEnabled = false; addView(body) }
    private val nav = LinearLayout(a).apply { orientation = HORIZONTAL; setPadding(dp(20), dp(8), dp(20), dp(14)) }
    private val foot = LinearLayout(a).apply { orientation = VERTICAL }

    init {
        orientation = VERTICAL
        setBackgroundColor(ink)
        addView(top, LayoutParams(-1, -2))
        addView(scroll, LayoutParams(-1, 0, 1f))
        addView(nav, LayoutParams(-1, -2))
        addView(foot, LayoutParams(-1, -2))
        Store.setNum(a, "tour", 1)
        draw()
    }

    private fun dp(v: Int) = (v * a.resources.displayMetrics.density).toInt()
    private fun fill(color: Int, r: Int = 16, stroke: Int = 0, w: Int = 1) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat(); if (stroke != 0) setStroke(dp(w), stroke) }
    private fun brand(r: Int) = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(pink, violet)).apply { cornerRadius = dp(r).toFloat() }

    private fun text(p: LinearLayout, s: String, size: Float, color: Int, bold: Boolean = false, top: Int = 0, bottom: Int = 0): TextView = TextView(a).apply {
        text = s; textSize = size; setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setLineSpacing(dp(3).toFloat(), 1f)
        setPadding(0, dp(top), 0, dp(bottom))
        p.addView(this)
    }

    private fun press(label: String, primary: Boolean, run: () -> Unit) = TextView(a).apply {
        text = label; textSize = 15.5f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
        setTextColor(if (primary) ink else Color.WHITE)
        background = if (primary) brand(14) else fill(raised, 14)
        setPadding(dp(16), dp(14), dp(16), dp(14))
        isFocusable = true
        setOnClickListener { run() }
    }

    // ------------------------------------------------------------------ moving around

    private fun go(to: Int) {
        if (to >= PAGES) { end(false); return }
        page = to.coerceAtLeast(0)
        Store.setNum(a, "tour_page", page)
        scroll.scrollTo(0, 0)
        draw()
    }

    private fun end(openAi: Boolean) {
        Store.setNum(a, "tour", 2)
        Store.setNum(a, "tour_page", 0)
        (a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(windowToken, 0)
        finished(openAi)
    }

    /** The phone's back button. Returns false on the first page, where back leaves the app. */
    fun back(): Boolean { if (page == 0) return false; go(page - 1); return true }

    /** Settings screens change what is done. Called when the app comes back into view. */
    fun refresh() { if (page in TURN_ON..ACCESS + 1) draw() }

    private fun draw() {
        top.removeAllViews(); body.removeAllViews(); nav.removeAllViews(); foot.removeAllViews()
        keys = null; board = null; typedLabel = null
        val dots = LinearLayout(a).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; contentDescription = "Step ${page + 1} of $PAGES" }
        for (i in 0 until PAGES) dots.addView(View(a).apply { background = fill(if (i <= page) pink else line, 3) }, LayoutParams(dp(if (i == page) 22 else 12), dp(5)).apply { marginEnd = dp(5) })
        top.addView(dots, LayoutParams(0, -2, 1f))
        if (page < PAGES - 1) top.addView(TextView(a).apply {
            text = "Skip tour"; textSize = 14f; setTextColor(dim); gravity = Gravity.CENTER
            setPadding(dp(12), dp(12), dp(12), dp(12)); setOnClickListener { end(false) }
        })
        when (page) {
            0 -> welcome(); 1 -> replies(); 2 -> typing(); THEME -> theme(); SIZE -> size(); TURN_ON -> turnOn(); ACCESS -> access(); ACCESS + 1 -> readerAndAi(); else -> last()
        }
        if (page > 0) nav.addView(press("Back", false) { go(page - 1) }, LayoutParams(0, -2, 1f).apply { marginEnd = dp(10) })
        val label = when (page) {
            0 -> "Show me around"
            THEME -> "Use " + Store.skin(a).name
            SIZE -> "This feels right"
            TURN_ON -> if (a.imeSelected()) "Next" else "Later"
            ACCESS -> if (a.needs().all { it.done }) "Next" else "Later"
            PAGES - 1 -> "Start using Subtext"
            else -> "Next"
        }
        nav.addView(press(label, if (page == TURN_ON) a.imeSelected() else page != ACCESS || a.needs().all { it.done }) { go(page + 1) }, LayoutParams(0, -2, 2f))
    }

    private fun title(s: String, sub: String) {
        text(body, s, 28f, Color.WHITE, true, top = 6)
        text(body, sub, 15.5f, dim, top = 8, bottom = 18)
    }

    // ------------------------------------------------------------------ pages

    private fun welcome() {
        body.addView(TextView(a).apply { text = "✦"; textSize = 30f; gravity = Gravity.CENTER; setTextColor(ink); background = brand(20) }, LayoutParams(dp(68), dp(68)).apply { topMargin = dp(18); bottomMargin = dp(18) })
        text(body, "Welcome to Subtext", 32f, Color.WHITE, true)
        text(body, "A keyboard with a reply for every chat. It takes two minutes to set up.", 16f, dim, top = 8, bottom = 22)
        for ((t, s) in listOf(
            "It writes replies" to "Open a chat, tap Reply, pick one of three.",
            "It fixes your typing" to "English and Hinglish, names and places too.",
            "It stays private" to "No Subtext server. Your chat goes to the AI you pick, when you tap."
        )) {
            val b = LinearLayout(a).apply { orientation = VERTICAL; background = fill(surface, 18, line); setPadding(dp(18), dp(14), dp(18), dp(15)) }
            text(b, t, 16.5f, Color.WHITE, true); text(b, s, 14.5f, dim, top = 3)
            body.addView(b, LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
        }
    }

    private fun bubble(p: LinearLayout, s: String, mine: Boolean) = p.addView(TextView(a).apply {
        text = s; textSize = 16f; setTextColor(if (mine) ink else Color.WHITE)
        background = fill(if (mine) pink else raised, 18)
        setPadding(dp(15), dp(10), dp(15), dp(11))
        maxWidth = dp(270)
    }, LayoutParams(-2, -2).apply { gravity = if (mine) Gravity.END else Gravity.START; bottomMargin = dp(8) })

    private fun replies() {
        title("Tap Reply. Pick one.", "Subtext reads the open chat when you ask, then writes three answers in your style.")
        val chat = LinearLayout(a).apply { orientation = VERTICAL; background = fill(surface, 20, line); setPadding(dp(14), dp(16), dp(14), dp(10)) }
        bubble(chat, "are you free friday or are you being mysterious again", false)
        val pick = TextView(a).apply { visibility = View.GONE }
        chat.addView(pick)
        for ((tag, s) in listOf("Playful" to "mysterious, but free after 7", "Direct" to "Free. Dinner at 8?", "Curious" to "depends. what's the plan?")) {
            val c = LinearLayout(a).apply { orientation = VERTICAL; background = fill(raised, 14, line); setPadding(dp(14), dp(10), dp(14), dp(11)) }
            text(c, tag.uppercase(), 11f, pink, true); text(c, s, 15.5f, Color.WHITE, top = 2)
            c.setOnClickListener {
                pick.apply {
                    text = s; textSize = 16f; setTextColor(ink); background = fill(pink, 18); setPadding(dp(15), dp(10), dp(15), dp(11)); visibility = View.VISIBLE
                    layoutParams = LayoutParams(-2, -2).apply { gravity = Gravity.END; bottomMargin = dp(10) }
                }
            }
            chat.addView(c, LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        body.addView(chat)
        text(body, "Tap an answer to see it work. In a real chat it goes into your text box, and you press send.", 14f, dim, top = 12)
        text(body, "Modes change the tone: Rizz, Work, Family, Peace and more. Improve sharpens your own words. Decode explains theirs.", 14f, dim, top = 10)
    }

    private fun typing() {
        title("Type fast. Fix later.", "Typos, names and wrong words get fixed on your phone, with no internet.")
        val c = LinearLayout(a).apply { orientation = VERTICAL; background = fill(surface, 20, line); setPadding(dp(18), dp(15), dp(18), dp(16)) }
        text(c, "Type four dots at the end", 15f, Color.WHITE, true)
        val sample = text(c, TYPO + "....", 17f, 0xFFFFB4C8.toInt(), top = 8)
        val b = press("See the fix", false) {}
        b.setOnClickListener { val fixed = sample.text.toString() == FIXED; sample.text = if (fixed) "$TYPO...." else FIXED; sample.setTextColor(if (fixed) 0xFFFFB4C8.toInt() else ok); b.text = if (fixed) "See the fix" else "Again" }
        c.addView(b, LayoutParams(-1, -2).apply { topMargin = dp(12) })
        body.addView(c, LayoutParams(-1, -2).apply { bottomMargin = dp(12) })
        for ((k, s) in listOf(
            "Slide" to "Draw through the letters instead of tapping.",
            "Space bar" to "Slide along it to move the cursor.",
            "😊" to "Emoji with search, GIFs and your clipboard.",
            "🔑" to "Login codes show above the keys. One tap fills them."
        )) {
            val r = LinearLayout(a).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, dp(6)) }
            r.addView(TextView(a).apply { text = k; textSize = 13.5f; typeface = Typeface.DEFAULT_BOLD; setTextColor(Color.WHITE); gravity = Gravity.CENTER; background = fill(raised, 10); setPadding(dp(6), dp(9), dp(6), dp(9)) }, LayoutParams(dp(96), -2).apply { marginEnd = dp(14) })
            r.addView(TextView(a).apply { text = s; textSize = 14.5f; setTextColor(dim) }, LayoutParams(0, -2, 1f))
            body.addView(r)
        }
    }

    private fun theme() {
        title("Pick your theme", "The keyboard below changes as you tap. Type on it.")
        val row = LinearLayout(a).apply { orientation = HORIZONTAL }
        for ((i, sk) in Skin.all.withIndex()) {
            val on = sk.id == Store.skin(a).id
            val b = LinearLayout(a).apply {
                orientation = VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(sk.bg, sk.bg2)).apply { cornerRadius = dp(14).toFloat(); setStroke(dp(if (on) 3 else 1), if (on) pink else 0xFF4A505D.toInt()) }
                setPadding(dp(2), dp(15), dp(2), dp(12))
                contentDescription = sk.name + if (on) ", selected" else ""
                setOnClickListener { Store.setStr(a, "skin", sk.id); draw() }
            }
            val ks = LinearLayout(a).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER }
            for (n in 0 until 3) ks.addView(View(a).apply { background = fill(if (n == 2) pink else sk.key, 3) }, LayoutParams(dp(12), dp(16)).apply { marginStart = dp(2); marginEnd = dp(2) })
            b.addView(ks)
            b.addView(TextView(a).apply { text = sk.name; textSize = 11.5f; maxLines = 1; setTextColor(sk.text); gravity = Gravity.CENTER; setPadding(0, dp(9), 0, 0) })
            row.addView(b, LayoutParams(0, -2, 1f).apply { if (i < Skin.all.size - 1) marginEnd = dp(7) })
        }
        body.addView(row)
        tryBox()
        showBoard()
    }

    private fun choices(names: List<String>, selected: Int, pick: (Int) -> Unit): LinearLayout {
        val row = LinearLayout(a).apply { orientation = HORIZONTAL }
        for ((i, n) in names.withIndex()) row.addView(TextView(a).apply {
            text = n; textSize = 13.5f; maxLines = 1; gravity = Gravity.CENTER
            typeface = if (i == selected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            setTextColor(if (i == selected) ink else Color.WHITE)
            background = if (i == selected) brand(12) else fill(raised, 12)
            setPadding(dp(2), dp(13), dp(2), dp(13))
            contentDescription = n + if (i == selected) ", selected" else ""
            setOnClickListener { pick(i) }
        }, LayoutParams(0, -2, 1f).apply { if (i < names.size - 1) marginEnd = dp(7) })
        return row
    }

    private fun size() {
        title("Which size feels right?", "Pick one, then type a few words below with your thumbs.")
        val now = Store.num(a, "keyh", 46).coerceIn(36, 64)
        val holder = LinearLayout(a).apply { orientation = VERTICAL }
        fun pickRow() {
            holder.removeAllViews()
            val h = Store.num(a, "keyh", 46)
            holder.addView(choices(sizes.map { it.first }, sizes.indexOfFirst { it.second == h }) { i -> Store.setNum(a, "keyh", sizes[i].second); draw() })
        }
        pickRow()
        body.addView(holder)
        tryBox()
        body.addView(SeekBar(a).apply {
            max = 28; progress = now - 36
            contentDescription = "Key height"
            setPadding(dp(14), dp(16), dp(14), dp(10))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, v: Int, user: Boolean) { if (user) { Store.setNum(a, "keyh", 36 + v); pickRow(); showBoard() } }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        }, LayoutParams(-1, -2))
        body.addView(choices(listOf("Both hands", "Left thumb", "Right thumb"), Store.num(a, "onehand", 0).coerceIn(0, 2)) { i -> Store.setNum(a, "onehand", i); draw() }, LayoutParams(-1, -2).apply { topMargin = dp(4) })
        showBoard()
    }

    private fun row(n: String, isDone: Boolean, t: String, s: String, run: () -> Unit) {
        val r = LinearLayout(a).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; background = fill(if (isDone) 0xFF14241F.toInt() else surface, 16, if (isDone) 0 else line); setPadding(dp(14), dp(15), dp(14), dp(15)); setOnClickListener { run() } }
        r.addView(TextView(a).apply { text = if (isDone) "✓" else n; textSize = 15f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER; setTextColor(ink); background = if (isDone) fill(ok, 17) else brand(17) }, LayoutParams(dp(34), dp(34)).apply { marginEnd = dp(14) })
        val col = LinearLayout(a).apply { orientation = VERTICAL }
        text(col, t, 16f, Color.WHITE, true); text(col, if (isDone) "Done" else s, 14f, if (isDone) ok else dim, top = 2)
        r.addView(col, LayoutParams(0, -2, 1f))
        body.addView(r, LayoutParams(-1, -2).apply { bottomMargin = dp(10) })
    }

    private fun turnOn() {
        val on = a.imeEnabled(); val sel = a.imeSelected()
        title(if (sel) "Subtext is your keyboard" else "Turn on the keyboard", if (sel) "Your theme and size are already in place." else "Two taps in Android's own screens. Then come back here.")
        row("1", on, "Enable Subtext", "Find Subtext in the list and switch it on.") { a.open(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        row("2", sel, "Switch to Subtext", if (on) "Pick Subtext in the list." else "Do step 1 first.") {
            if (a.imeEnabled()) (a.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker() else a.open(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }
        if (!on) text(body, "Android warns that a keyboard sees what you type. It shows this for every keyboard. Subtext keeps your typing on this phone, and sends text to your AI only when you use an AI button.", 14f, dim, top = 8)
    }

    private fun access() {
        if (BuildConfig.PLAY_STORE) { title("Share on your terms", "Share text or a screenshot to Subtext. No SMS, notification or broad photo access is needed."); return }
        val needs = a.needs(); val left = needs.count { !it.done }
        title(if (left == 0) "Screenshots and codes are on" else "Turn on screenshots and codes", if (left == 0) "They show above the keys when you need them." else "Without these, Subtext has no screenshot or login code to offer. Typing works either way.")
        for ((i, x) in needs.withIndex()) row("${i + 1}", x.done, x.title, x.why) { x.ask() }
        if (left > 0) {
            body.addView(press(if (left == 1) "Turn it on" else "Turn on all $left", true) { a.askAll() }, LayoutParams(-1, -2).apply { topMargin = dp(4) })
            text(body, "For photos choose Allow all. With Select photos, Android hides every new screenshot from Subtext.", 14f, dim, top = 12)
            if (Build.VERSION.SDK_INT >= 33) text(body, "See \"Restricted setting\"? Open App info, tap the three dots, choose Allow restricted settings, then try again.", 14f, dim, top = 8)
        }
    }

    private fun readerAndAi() {
        if (BuildConfig.PLAY_STORE) {
            title("Turn on replies", "Typing works without AI. Share a screenshot or paste chat text for help.")
            row("1", Store.hasKey(a) && Store.model(a).isNotEmpty(), "Connect an AI", "Claude, Gemini or Grok, with your own key. You pay them directly.") { end(true) }
            return
        }
        title("Turn on replies", "Both steps are optional. Typing works without them.")
        row("1", a.readerOn(), "Allow the chat reader", "Lets Subtext see the open chat when you tap Reply.") { a.open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        row("2", Store.hasKey(a) && Store.model(a).isNotEmpty(), "Connect an AI", "Claude, Gemini or Grok, with your own key. You pay them directly.") { end(true) }
        text(body, "The reader uses Android's accessibility access, so your phone will show a security alert about it. Skip it if you prefer: you still get replies from a shared screenshot. It ignores password boxes. Some banking apps refuse to open while it is on, so Home has an off switch.", 14f, dim, top = 8)
        if (!a.readerOn() && Build.VERSION.SDK_INT >= 33) {
            text(body, "See \"Restricted setting\"? Open App info, tap the three dots, choose Allow restricted settings, then try again.", 14f, dim, top = 10, bottom = 10)
            body.addView(press("Open App info", false) { a.open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + a.packageName))) }, LayoutParams(-1, -2))
        }
    }

    private fun last() {
        title(if (a.imeSelected()) "You are ready" else "Almost there", if (a.imeSelected()) "Tap the box and type. This is your real keyboard." else "Subtext is not your keyboard yet. Home has the steps when you want them.")
        body.addView(EditText(a).apply {
            hint = "Type here"; textSize = 16.5f; setTextColor(Color.WHITE); setHintTextColor(0xFF7A8290.toInt())
            background = fill(surface, 16, line); setPadding(dp(16), dp(14), dp(16), dp(14)); minLines = 2; gravity = Gravity.TOP
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        }, LayoutParams(-1, -2).apply { bottomMargin = dp(16) })
        text(body, "Try these", 15f, Color.WHITE, true, bottom = 4)
        for (s in listOf("Type: im going yo dubai....", "Slide a finger through h, e, l, o.", "Tap 😊 and search for birthday.")) text(body, s, 15f, dim, top = 5)
        text(body, "Change the theme and size any time in the Typing tab. To see this tour again, open the You tab.", 14f, dim, top = 18)
    }

    // ------------------------------------------------------------------ the keyboard you try

    private fun tryBox() {
        typedLabel = TextView(a).apply {
            textSize = 16.5f; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.START
            background = fill(surface, 14, line); setPadding(dp(16), dp(13), dp(16), dp(13))
        }
        body.addView(typedLabel, LayoutParams(-1, -2).apply { topMargin = dp(16) })
        showTyped()
    }

    private fun showTyped() = typedLabel?.run {
        text = if (typed.isEmpty()) "What you type shows here" else "$typed▏"
        setTextColor(if (typed.isEmpty()) 0xFF7A8290.toInt() else Color.WHITE)
    }

    private inner class Keyboard : KeyListener {
        override fun onChar(s: String) {
            if (typed.length > 200) typed.setLength(0)
            typed.append(if (shift > 0) s.uppercase() else s)
            if (shift > 0) { shift = 0; keys?.shift = 0 }
            showTyped()
        }
        override fun onBack(word: Boolean) {
            if (word) typed.setLength(typed.toString().trimEnd().lastIndexOf(' ') + 1)
            else if (typed.isNotEmpty()) typed.setLength(typed.offsetByCodePoints(typed.length, -1))
            showTyped()
        }
        override fun onShift() { shift = if (shift == 0) 1 else 0; keys?.shift = shift }
        override fun onSwitch(target: String) {}
        override fun onSpace() { if (typed.isNotEmpty()) typed.append(' '); showTyped() }
        override fun onEnter() { typed.setLength(0); showTyped() }
        override fun onCursor(dir: Int) {}
        override fun onPicker() {}
        override fun onGlide(xs: FloatArray, ys: FloatArray, count: Int) {}
    }

    /** The real key view with the chosen theme and size, at the bottom edge where the keyboard will sit. */
    private fun showBoard() {
        val skin = Store.skin(a)
        val old = board
        val b = LinearLayout(a).apply {
            orientation = VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(skin.bg, skin.bg2))
            setPadding(dp(3), dp(5), dp(3), 0)
        }
        val strip = LinearLayout(a).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), 0, dp(4), 0) }
        for ((i, s) in listOf("✨ Reply", "Improve", "Decode").withIndex()) strip.addView(TextView(a).apply {
            text = s; textSize = 14f; gravity = Gravity.CENTER; setTextColor(if (i == 0) ink else skin.text)
            typeface = if (i == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            background = fill(if (i == 0) pink else skin.keyAlt, 15)
        }, LayoutParams(0, dp(32), 1f).apply { marginStart = dp(3); marginEnd = dp(3) })
        b.addView(strip, LayoutParams(-1, dp(42)))
        fun row(s: String) = s.map { Key(it.toString(), it.toString(), 1f, Kind.CHAR, emptyList(), true) }
        val rows = listOf(
            KeyRow(row("qwertyuiop")), KeyRow(row("asdfghjkl"), 18f),
            KeyRow(listOf(Key("⇧", "", 1.5f, Kind.SHIFT)) + row("zxcvbnm") + Key("⌫", "", 1.5f, Kind.BACK)),
            KeyRow(listOf(Key("?123", "", 1.5f, Kind.SWITCH), Key(",", ","), Key("😊", "", 1f, Kind.SWITCH), Key("", " ", 4f, Kind.SPACE), Key(".", "."), Key("⏎", "", 1.5f, Kind.ENTER)))
        )
        val land = a.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val h = Store.num(a, "keyh", 46).coerceIn(36, 64)
        val v = KeysView(a, rows, dp(if (land) minOf(h, 40) else h), Keyboard(), Store.haptic(a), Store.flag(a, "sound", false), Store.flag(a, "popups"), skin, false, Store.flag(a, "capkeys", false))
        v.shift = shift
        v.enterLabel = "⏎"
        keys = v
        val hold = LinearLayout(a)
        val side = if (land) 0 else (a.resources.displayMetrics.widthPixels * 0.17f).toInt()
        val hand = Store.num(a, "onehand", 0)
        hold.setPadding(if (hand == 2) side else 0, 0, if (hand == 1) side else 0, 0)
        hold.addView(v, LayoutParams(-1, -2))
        b.addView(hold, LayoutParams(-1, -2))
        if (old != null) foot.removeView(old)
        foot.addView(b, ViewGroup.LayoutParams(-1, -2))
        board = b
    }
}

/** The typing page shows this message and its fix. A unit test checks the fixer gives exactly this. */
const val TYPO = "i shlud reach dubai tommorow, tell priya"
const val FIXED = "I should reach Dubai tomorrow, tell Priya"
