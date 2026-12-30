package app.subtext

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.text.NumberFormat
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val io = Executors.newSingleThreadExecutor()

    private val pink = 0xFFFF5C8A.toInt()
    private val violet = 0xFFA78BFA.toInt()
    private val ink = 0xFF0D0F13.toInt()
    private val surface = 0xFF171A21.toInt()
    private val raised = 0xFF222630.toInt()
    private val line = 0xFF2A2F3A.toInt()
    private val dim = 0xFF969DAA.toInt()
    private val ok = 0xFF34D399.toInt()
    private val amber = 0xFFF59E0B.toInt()

    private var tab = 0
    private lateinit var page: LinearLayout
    private lateinit var tabRow: LinearLayout
    private lateinit var scroll: ScrollView
    private var aiNote = ""

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun fill(color: Int, r: Int = 16, stroke: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = dp(r).toFloat()
        if (stroke != 0) setStroke(dp(1), stroke)
    }
    private fun brand(r: Int = 12) = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(pink, violet)).apply { cornerRadius = dp(r).toFloat() }

    // ------------------------------------------------------------------ small UI kit

    private fun text(parent: LinearLayout, s: String, size: Float, color: Int, bold: Boolean = false, top: Int = 0, bottom: Int = 0): TextView {
        val t = TextView(this).apply {
            text = s
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
            setLineSpacing(dp(2).toFloat(), 1f)
            setPadding(0, dp(top), 0, dp(bottom))
        }
        parent.addView(t)
        return t
    }

    private fun card(title: String, sub: String = ""): LinearLayout {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = fill(surface, 20, line)
            setPadding(dp(18), dp(16), dp(18), dp(18))
        }
        text(box, title, 17f, Color.WHITE, true)
        if (sub.isNotEmpty()) text(box, sub, 13.5f, dim, top = 3)
        box.addView(View(this), LinearLayout.LayoutParams(-1, dp(12)))
        page.addView(box, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(14) })
        return box
    }

    private fun button(parent: LinearLayout, label: String, primary: Boolean = false, onTap: () -> Unit): TextView {
        val b = TextView(this).apply {
            text = label
            textSize = 14.5f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(if (primary) ink else Color.WHITE)
            background = if (primary) brand() else fill(raised, 12)
            setPadding(dp(14), dp(13), dp(14), dp(13))
            setOnClickListener { onTap() }
        }
        parent.addView(b, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
        return b
    }

    /** A text field that saves itself as the user types. */
    private fun field(parent: LinearLayout, label: String, hint: String, value: String, lines: Int = 1, secret: Boolean = false, onChange: ((String) -> Unit)? = null): EditText {
        if (label.isNotEmpty()) text(parent, label, 12.5f, dim, top = 10, bottom = 5)
        val e = EditText(this).apply {
            this.hint = hint
            setText(value)
            textSize = 14.5f
            setTextColor(Color.WHITE)
            setHintTextColor(0xFF5E6572.toInt())
            background = fill(ink, 12, line)
            setPadding(dp(13), dp(11), dp(13), dp(11))
            if (lines > 1) {
                minLines = lines
                gravity = Gravity.TOP
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            } else if (secret) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            }
        }
        if (onChange != null) e.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { onChange(s?.toString() ?: "") }
        })
        parent.addView(e, LinearLayout.LayoutParams(-1, -2))
        return e
    }

    private fun segmented(parent: LinearLayout, label: String, options: List<String>, selected: Int, onPick: (Int) -> Unit) {
        if (label.isNotEmpty()) text(parent, label, 12.5f, dim, top = 10, bottom = 5)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = fill(ink, 12, line)
            setPadding(dp(3), dp(3), dp(3), dp(3))
        }
        fun paint(sel: Int) {
            for (i in 0 until row.childCount) {
                val t = row.getChildAt(i) as TextView
                t.background = if (i == sel) brand(10) else null
                t.setTextColor(if (i == sel) ink else Color.WHITE)
                t.typeface = if (i == sel) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
        }
        for ((i, o) in options.withIndex()) {
            val t = TextView(this).apply {
                text = o
                textSize = 13.5f
                gravity = Gravity.CENTER
                maxLines = 1
                setPadding(dp(4), dp(9), dp(4), dp(9))
                setOnClickListener { paint(i); onPick(i) }
            }
            row.addView(t, LinearLayout.LayoutParams(0, -2, 1f))
        }
        paint(selected)
        parent.addView(row, LinearLayout.LayoutParams(-1, -2))
    }

    private fun toggle(parent: LinearLayout, title: String, sub: String, name: String, def: Boolean = true, after: (() -> Unit)? = null) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, dp(7), 0, dp(7)) }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        text(col, title, 14.5f, Color.WHITE)
        if (sub.isNotEmpty()) text(col, sub, 12.5f, dim, top = 1)
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(Switch(this).apply {
            isChecked = Store.flag(this@MainActivity, name, def)
            setOnCheckedChangeListener { _, on -> Store.setFlag(this@MainActivity, name, on); after?.invoke() }
        })
        parent.addView(row)
    }

    /** A tappable link that opens the page in the browser. */
    private fun link(parent: LinearLayout, label: String, url: String) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = fill(raised, 12)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setOnClickListener {
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                catch (e: Exception) { toast("No browser found. Open " + url) }
            }
        }
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        text(col, label, 14.5f, Color.WHITE, true)
        text(col, url.removePrefix("https://"), 12f, violet)
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        row.addView(TextView(this).apply { text = "↗"; textSize = 18f; setTextColor(pink) })
        parent.addView(row, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    }

    /** Numbered how-to lines. */
    private fun steps(parent: LinearLayout, lines: List<String>) {
        for ((i, l) in lines.withIndex()) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(4), 0, dp(4)) }
            row.addView(TextView(this).apply {
                text = (i + 1).toString()
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(ink)
                background = brand(11)
            }, LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(10); topMargin = dp(1) })
            row.addView(TextView(this).apply {
                text = l
                textSize = 13.5f
                setTextColor(Color.WHITE)
                setLineSpacing(dp(2).toFloat(), 1f)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            parent.addView(row)
        }
    }

    private class Guide(val steps: List<String>, val links: List<Pair<String, String>>)

    private fun guide(p: Provider): Guide = when (p) {
        Provider.CLAUDE -> Guide(listOf(
            "Open the Anthropic Console and sign in or create an account.",
            "Add credit under Billing. The API is pay as you go.",
            "Open API keys, tap Create Key, and copy it.",
            "Paste it below and tap Save key and connect."
        ), listOf(
            "Get a Claude API key" to "https://console.anthropic.com/settings/keys",
            "Add credit" to "https://console.anthropic.com/settings/billing",
            "Claude pricing" to "https://www.anthropic.com/pricing#api"
        ))
        Provider.GEMINI -> Guide(listOf(
            "Open Google AI Studio and sign in with your Google account.",
            "Tap Create API key and pick or create a project.",
            "Copy the key.",
            "Paste it below and tap Save key and connect."
        ), listOf(
            "Get a Gemini API key" to "https://aistudio.google.com/apikey",
            "Gemini pricing and free limits" to "https://ai.google.dev/gemini-api/docs/pricing"
        ))
        Provider.GROK -> Guide(listOf(
            "Open the xAI Console and sign in or create an account.",
            "Add credit under Billing.",
            "Open API Keys, create a key, and copy it.",
            "Paste it below and tap Save key and connect."
        ), listOf(
            "Get a Grok API key" to "https://console.x.ai",
            "Grok models and pricing" to "https://docs.x.ai/docs/models"
        ))
    }

    private fun toast(s: String) = android.widget.Toast.makeText(this, s, android.widget.Toast.LENGTH_LONG).show()

    // ------------------------------------------------------------------ shell

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val shell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setBackgroundColor(ink) }

        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(20), dp(26), dp(20), dp(8)) }
        head.addView(TextView(this).apply {
            text = "✦"
            textSize = 20f
            gravity = Gravity.CENTER
            setTextColor(ink)
            background = brand(14)
        }, LinearLayout.LayoutParams(dp(44), dp(44)).apply { marginEnd = dp(13) })
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        text(titles, "Subtext", 25f, Color.WHITE, true)
        text(titles, "The keyboard with a reply for every chat", 13f, dim)
        head.addView(titles)
        shell.addView(head)

        tabRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = fill(surface, 16, line)
            setPadding(dp(4), dp(4), dp(4), dp(4))
        }
        shell.addView(tabRow, LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(16), dp(10), dp(16), dp(6)) })

        page = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(10), dp(16), dp(48)) }
        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(page) }
        shell.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        main = shell
        if (Tour.due(this)) startTour() else { setContentView(shell); render() }
        // An update check must never stop the app from opening.
        if (!BuildConfig.PLAY_STORE) {
        try { Updater.schedule(this) } catch (e: Exception) { Store.setStr(this, "upd_state", "Daily update checks are off: " + (e.message ?: "").take(80)) }
        if (System.currentTimeMillis() - Updater.checkedAt(this) > 12 * 60 * 60 * 1000L) lookForUpdate(false)
        }
        asked(intent)
    }

    private var photosSeen: Shots.Access? = null

    /** Android's own question when it is still open to asking. Its settings page when it is not. */
    private fun askPhotos() {
        if (Shots.access(this) == Shots.Access.SOME) photoSettings() else requestPermissions(Shots.wanted, 42)
    }

    private fun photoSettings() {
        toast("Permissions, then Photos and videos, then Always allow all")
        open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
    }

    /** The keyboard sends people here to turn photo access on. */
    private fun asked(i: Intent?) {
        if (BuildConfig.PLAY_STORE || i?.getStringExtra("ask") != "photos") return
        i.removeExtra("ask")
        if (tour == null) { tab = 2; render() }
        if (!Shots.allowed(this)) askPhotos()
    }

    override fun onNewIntent(intent: Intent?) { super.onNewIntent(intent); asked(intent) }

    private lateinit var main: View
    private var tour: Tour? = null

    private fun startTour() {
        val t = Tour(this) { openAi ->
            tour = null
            tab = if (openAi) 1 else 0
            setContentView(main)
            render()
        }
        tour = t
        setContentView(t)
    }

    /** Opens a system screen. Some phones lack one of them, and the app stays open then. */
    fun open(i: Intent) = try { startActivity(i) } catch (e: Exception) { toast("This phone does not offer that screen.") }

    @Deprecated("The replacement needs Android 13")
    override fun onBackPressed() { if (tour?.back() != true) @Suppress("DEPRECATION") super.onBackPressed() }

    override fun onResume() { super.onResume(); if (tour != null) tour?.refresh() else if (tab == 0 || tab == 2 && photosSeen != Shots.access(this)) render(false) }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // The keyboard picker is a dialog, so only the focus tells when it closes.
        if (tour != null) { if (hasFocus) tour?.refresh(); return }
        if (hasFocus && tab == 0 && currentFocus !is EditText) render(false)
    }

    private fun render(toTop: Boolean = true) {
        tabRow.removeAllViews()
        for ((i, name) in listOf("Home", "AI", "Typing", "You").withIndex()) {
            tabRow.addView(TextView(this).apply {
                text = name
                textSize = 14f
                gravity = Gravity.CENTER
                typeface = if (i == tab) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                setTextColor(if (i == tab) ink else dim)
                background = if (i == tab) brand(12) else null
                setPadding(0, dp(10), 0, dp(10))
                setOnClickListener { tab = i; render() }
            }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        page.removeAllViews()
        when (tab) { 0 -> home(); 1 -> ai(); 2 -> typing(); else -> you() }
        if (toTop) scroll.scrollTo(0, 0)
    }

    // ------------------------------------------------------------------ Home

    fun imeEnabled() = (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).enabledInputMethodList.any { it.packageName == packageName }
    fun notifOn() = (Settings.Secure.getString(contentResolver, "enabled_notification_listeners") ?: "").contains("$packageName/")

    /** One access a feature needs, with the reason people see. */
    class Need(val title: String, val why: String, val done: Boolean, val ask: () -> Unit)

    /** What the features that are switched on still need from Android. A feature switched off in Typing asks for nothing. */
    fun needs(): List<Need> {
        val l = ArrayList<Need>()
        if (Store.flag(this, "shots")) l.add(Need("Photos, for screenshots",
            if (Shots.access(this) == Shots.Access.SOME) "Only some photos are shared. Choose Always allow all." else "Offers your latest screenshot to paste. Choose Allow all.",
            Shots.allowed(this)) { askPhotos() })
        if (Store.flag(this, "otp")) {
            l.add(Need("SMS, for login codes", "Finds codes in your SMS for one-tap paste. Codes stay on this phone.", SmsCodes.allowed(this)) { requestPermissions(arrayOf(android.Manifest.permission.READ_SMS), 41) })
            l.add(Need("Notifications, for app and email codes", "Finds codes in notifications. Codes stay on this phone.", notifOn()) { open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) })
        }
        return l
    }

    /** Asks for everything missing in one go: Android's own questions first, then the notification screen. */
    fun askAll() {
        val ask = ArrayList<String>()
        if (Store.flag(this, "shots") && Shots.access(this) == Shots.Access.NONE) ask.addAll(Shots.wanted)
        if (Store.flag(this, "otp") && !SmsCodes.allowed(this)) ask.add(android.Manifest.permission.READ_SMS)
        if (ask.isNotEmpty()) requestPermissions(ask.toTypedArray(), 43) else needs().firstOrNull { !it.done }?.ask?.invoke()
    }

    private fun showAccess() { if (tour != null) tour?.refresh() else render(false) }

    fun imeSelected() = (Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: "").startsWith("$packageName/")
    fun readerOn() = (Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "").split(':').any { it.startsWith("$packageName/") }

    private fun step(parent: LinearLayout, n: Int, done: Boolean, title: String, sub: String, onTap: () -> Unit) {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = fill(if (done) 0xFF14241F.toInt() else raised, 14)
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { onTap() }
        }
        row.addView(TextView(this).apply {
            text = if (done) "✓" else n.toString()
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(ink)
            background = if (done) fill(ok, 15) else brand(15)
        }, LinearLayout.LayoutParams(dp(30), dp(30)).apply { marginEnd = dp(12) })
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        text(col, title, 14.5f, Color.WHITE, true)
        text(col, if (done) "Done" else sub, 12.5f, if (done) ok else dim)
        row.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
        if (!done) row.addView(TextView(this).apply { text = "›"; textSize = 22f; setTextColor(dim) })
        parent.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
    }

    private fun home() {
        val p = Store.provider(this)
        val s1 = imeEnabled(); val s2 = imeSelected(); val s3 = readerOn()
        val s4 = Store.hasKey(this) && Store.model(this).isNotEmpty()
        val needs = needs()
        val total = (if (BuildConfig.PLAY_STORE) 3 else 4) + needs.size
        val doneCount = (if (BuildConfig.PLAY_STORE) listOf(s1, s2, s4) else listOf(s1, s2, s3, s4)).count { it } + needs.count { it.done }
        val setup = card(if (doneCount == total) "You are all set" else "Setup", "$doneCount of $total steps done")
        step(setup, 1, s1, "Enable the Subtext keyboard", "Opens keyboard settings") { startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)) }
        step(setup, 2, s2, "Switch to Subtext", "Pick Subtext from the keyboard list") { (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker() }
        if (!BuildConfig.PLAY_STORE) step(setup, 3, s3, "Turn on the chat reader", "Lets Subtext see the open chat when you ask") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        step(setup, if (BuildConfig.PLAY_STORE) 3 else 4, s4, "Connect an AI", "Get a " + p.label + " key. The AI tab has the links.") { tab = 1; render() }
        for ((i, x) in needs.withIndex()) step(setup, 5 + i, x.done, x.title, x.why, x.ask)
        if (needs.count { !it.done } > 1) button(setup, "Turn on photos and codes", true) { askAll() }
        if (needs.any { !it.done }) text(setup, "Do not want one of these? Switch the feature off in Typing and it leaves this list.", 12.5f, dim, top = 8)
        if (!BuildConfig.PLAY_STORE && s3) button(setup, "Turn off chat reader (for banking apps)") {
            ChatReaderService.instance?.turnOff()
            toast("Chat reader off.")
            render(false)
        }
        if (!BuildConfig.PLAY_STORE && (!s3 || needs.any { !it.done })) {
            text(setup, "A step blocked by a \"Restricted setting\" or \"App was denied access\" notice? Open App info, tap the three dots at the top right, choose Allow restricted settings, then try again.", 12.5f, dim, top = 4)
            button(setup, "Open App info") { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }
        }

        if (!BuildConfig.PLAY_STORE) {
        val up = Updater.known(this)
        val uc = card(if (up != null) "Update to " + up.name else "Updates", "You have version " + Updater.currentName(this) + ". New versions come from Subtext's GitHub releases.")
        if (up != null && up.notes.isNotBlank()) text(uc, up.notes.take(400), 13.5f, Color.WHITE, bottom = 4)
        val state = updNote.ifEmpty { Store.str(this, "upd_state") }
        if (state.isNotEmpty()) text(uc, state, 13f, amber, top = 2)
        if (up != null) button(uc, "Update now", true) { updateNow(up) }
        else button(uc, "Check for updates") { lookForUpdate(true) }
        toggle(uc, "Install updates by itself", "Overnight, while charging on Wi-Fi. Needs Android 12 or later, and one update installed by hand first.", "upd_auto", false)

        val alert = card("Seen a security alert?", "Samsung and Google warn about apps with accessibility access. The alert is correct: the chat reader is able to see your screen and scroll a chat.")
        text(alert, "Subtext uses it for three things: reading the open screen when you tap a button, scrolling up when you tap Open in Claude, and spotting login codes in notifications. Codes stay on your phone.", 13.5f, Color.WHITE, top = 2, bottom = 4)
        text(alert, "Not comfortable? Tap Remove access on the alert. Typing, autocorrect, emoji and GIFs keep working. For replies, share a screenshot to Subtext.", 13.5f, dim, bottom = 4)

        val bank = card("Banking apps", "Some banks, like Axis Mobile, refuse to open while any app has accessibility on. Subtext's chat reader uses accessibility, so turn it off before banking and on again after. Subtext skips the banking apps it recognises either way.")
        text(bank, "Fastest way: set a shortcut once.", 13.5f, Color.WHITE, true, top = 2, bottom = 4)
        steps(bank, listOf(
            "Open Accessibility settings below, then Installed apps, then Subtext chat reader.",
            "Turn on Subtext chat reader shortcut.",
            "Pick a shortcut, e.g. press and hold both volume buttons for 3 seconds.",
            "From then on, that shortcut switches the reader on or off from anywhere."
        ))
        button(bank, "Open Accessibility settings") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        text(bank, "Without the reader, everything except reading the open chat still works: typing, AI on shared screenshots or pasted chats, GIFs, clipboard, one-tap codes from SMS. The keyboard also has Reader off in its ⋯ More menu.", 12.5f, dim, top = 8)

        } else {
            card("Updates", "New versions are delivered by Google Play.")
            card("Private by choice", "Share a screenshot or paste text to Subtext when you want AI help. This build does not read SMS, notifications, or open chats automatically.")
        }
        val u = Store.usage(this)
        val nf = NumberFormat.getIntegerInstance()
        val aed = Store.aed(this)
        val money = { v: Double -> Pricing.money(v, aed) }
        val spendCard = card("Cost", "Worked out from the tokens each provider reports and its published price. Your provider bills you directly.")
        var dayUsd = 0.0; var allUsd = 0.0
        for (q in Provider.entries) { val sp = Store.spend(this, q); dayUsd += sp[0]; allUsd += sp[1] }
        fun tiles(a: Pair<String, String>, b: Pair<String, String>, big: Boolean) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for ((i, t) in listOf(a, b).withIndex()) {
                val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; background = fill(raised, 14); setPadding(dp(14), dp(12), dp(14), dp(12)) }
                text(box, t.first, if (big) 22f else 18f, Color.WHITE, true)
                text(box, t.second, 12f, dim)
                row.addView(box, LinearLayout.LayoutParams(0, -2, 1f).apply { if (i == 0) marginEnd = dp(8) })
            }
            spendCard.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        tiles(money(dayUsd) to "spent today", money(allUsd) to "spent all time", true)
        tiles(nf.format(u[1]) to "tokens today", nf.format(u[3]) to "tokens all time", false)
        if (u[2] > 0) {
            val per = allUsd / u[2]
            text(spendCard, "About " + money(per) + " per request on average. 100 replies a day comes to about " + money(per * 100 * 30) + " a month.", 13f, Color.WHITE, top = 2)
        }
        text(spendCard, "By provider", 12.5f, dim, top = 12, bottom = 4)
        for (q in Provider.entries) {
            val sp = Store.spend(this, q)
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(5), 0, dp(5)) }
            val l = TextView(this).apply { text = q.label; textSize = 14f; setTextColor(Color.WHITE) }
            val r = TextView(this).apply {
                text = money(sp[0]) + " today · " + money(sp[1]) + " total · " + nf.format(sp[3].toLong()) + " req"
                textSize = 12.5f; setTextColor(dim); gravity = Gravity.END
            }
            row.addView(l, LinearLayout.LayoutParams(0, -2, 0.7f)); row.addView(r, LinearLayout.LayoutParams(0, -2, 2f))
            spendCard.addView(row)
        }
        if (Store.unpriced(this) > 0) text(spendCard, Store.unpriced(this).toString() + " requests used a model with no known price and count as $0. Set its price in the AI tab.", 12.5f, amber, top = 6)
        text(spendCard, nf.format(u[4]) + " requests answered from saved answers, free.", 12.5f, dim, top = 6)
        segmented(spendCard, "Show money in", listOf("US dollars", "UAE dirhams"), if (aed) 1 else 0) { Store.setFlag(this, "aed", it == 1); render(false) }
        button(spendCard, "Reset counters") { Store.resetUsage(this); render(false) }

        val tryIt = card("Try it", "Paste a chat and tap Load, or share a chat screenshot to Subtext from any app. Start lines with ME: or THEM:.")
        val paste = field(tryIt, "", "THEM: you free friday?\nME: depends who is asking", "", 4)
        button(tryIt, "Load this chat", true) {
            val t = paste.text.toString().trim()
            if (t.isNotEmpty()) { Store.setManual(this, t); toast("Loaded for 15 minutes. Open the keyboard and tap Reply.") }
        }
        field(tryIt, "Test the keyboard", "Type here", "")
    }

    private var updNote = ""

    private fun lookForUpdate(loud: Boolean) {
        if (loud) { updNote = "Checking…"; if (tab == 0) render(false) }
        io.execute {
            val msg = try { if (Updater.check(this) == null) "You have the latest version." else "" } catch (e: Exception) {
                if (e is java.net.UnknownHostException) "No connection. Check your internet." else e.message ?: "The check failed."
            }
            runOnUiThread { val had = updNote; updNote = if (loud) msg else had; if (tab == 0 && !isFinishing && currentFocus !is EditText) render(false) }
        }
    }

    private fun updateNow(info: Updater.Info) {
        if (!packageManager.canRequestPackageInstalls()) {
            toast("Allow Subtext to install updates, then tap Update now again.")
            startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return
        }
        Store.setStr(this, "upd_state", "")
        updNote = "Downloading " + info.name + "…"
        render(false)
        io.execute {
            val msg = try {
                // A newer release may be out since the last check, and the download is always the newest.
                Updater.install(this, Updater.download(this, Updater.check(this) ?: info)); "Installing…"
            } catch (e: Exception) { e.message ?: "The update failed." }
            runOnUiThread { updNote = msg; if (tab == 0) render(false) }
        }
    }

    // ------------------------------------------------------------------ AI

    private fun connect(p: Provider, then: () -> Unit) {
        val key = Store.key(this, p)
        if (key.isEmpty()) { aiNote = "Paste a key first."; then(); return }
        aiNote = "Connecting to " + p.label + "…"
        then()
        io.execute {
            val msg = try {
                val list = Llm.models(p, key)
                Store.setModelList(this, p, list)
                if (Store.model(this, p).isEmpty() || (list.isNotEmpty() && !list.contains(Store.model(this, p)))) Store.setModel(this, p, Llm.pickDefault(p, list))
                "Connected. " + list.size + " models found. Using " + Store.model(this, p) + "."
            } catch (e: Exception) {
                when (e) {
                    is java.net.UnknownHostException, is java.net.SocketTimeoutException -> "No connection. Check your internet."
                    else -> e.message ?: "Connection failed."
                }
            }
            runOnUiThread { aiNote = msg; if (tab == 1) render(false) }
        }
    }

    private fun ai() {
        val p = Store.provider(this)
        val c = card("AI provider", "Pick who writes your replies. Each one needs its own API key.")
        segmented(c, "", Provider.entries.map { it.label }, Provider.entries.indexOf(p)) { Store.setProvider(this, Provider.entries[it]); aiNote = ""; render(false) }
        val has = Store.hasKey(this, p)
        val gd = guide(p)
        if (!has) {
            text(c, "How to get a " + p.label + " key", 14f, Color.WHITE, true, top = 14, bottom = 4)
            steps(c, gd.steps)
        }
        for ((label, url) in gd.links) link(c, label, url)
        text(c, if (has) "● Key saved" else "● No key yet", 13f, if (has) ok else amber, true, top = 14)
        val keyField = field(c, p.label + " API key from " + p.keyUrl, p.keyHint, "", secret = true)
        text(c, "Stored encrypted on this phone.", 12f, dim, top = 5)
        if (aiNote.isNotEmpty()) text(c, aiNote, 13f, Color.WHITE, top = 8)
        button(c, if (has) "Replace key and connect" else "Save key and connect", true) {
            val k = keyField.text.toString().trim()
            if (k.isNotEmpty()) Store.setKey(this, p, k)
            connect(p) { render(false) }
        }
        if (has) button(c, "Remove key") { Store.setKey(this, p, ""); aiNote = ""; render(false) }

        val m = card("Model", "Small, fast models cost the fewest tokens and answer quickest.")
        val cur = Store.model(this, p)
        text(m, if (cur.isEmpty()) "No model chosen" else cur, 15f, if (cur.isEmpty()) amber else Color.WHITE, true)
        val aedOn = Store.aed(this)
        if (cur.isNotEmpty()) {
            val pc = Store.price(this, cur)
            if (pc != null) {
                text(m, "$" + pc.first + " per 1M tokens in · $" + pc.second + " per 1M out", 13f, dim, top = 4)
                text(m, "A typical reply costs about " + Pricing.money(Pricing.cost(pc, 1100, 300), aedOn) +
                    ". 1,000 replies cost about " + Pricing.money(Pricing.cost(pc, 1100, 300) * 1000, aedOn) + ".", 13f, ok, top = 2)
            } else text(m, "No known price for this model. Enter it below from the provider's pricing page so costs add up.", 13f, amber, top = 4)
            field(m, "Custom price, USD per 1M tokens: input, output", "0.10, 0.50", Store.str(this, "price_" + cur)) { Store.setPrice(this, cur, it) }
        }
        button(m, "Choose from my models") {
            val list = Store.modelList(this, p)
            if (list.isEmpty()) { connect(p) { render(false) }; return@button }
            val shown = list.sortedBy { Store.price(this, it)?.let { pc -> pc.first + pc.second * 0.3 } ?: 9999.0 }
            val labels = shown.map { id ->
                val pc = Store.price(this, id)
                if (pc == null) id else id + "\n≈ " + Pricing.money(Pricing.cost(pc, 1100, 300) * 1000, Store.aed(this)) + " per 1,000 replies"
            }
            AlertDialog.Builder(this).setTitle(p.label + " models, cheapest first")
                .setItems(labels.toTypedArray()) { _, i -> Store.setModel(this, p, shown[i]); render(false) }.show()
        }
        field(m, "Or type a model id", "model id", "") { if (it.trim().length > 3) Store.setModel(this, p, it) }

        val t = card("Token saver", "Fewer tokens means lower cost and faster replies.")
        segmented(t, "How much chat to send", listOf("Lean · 8", "Balanced · 14", "Deep · 30"), Store.num(this, "depth", 1)) { Store.setNum(this, "depth", it) }
        text(t, "The number is how many recent messages go to the AI. Lean also trims long messages and style samples.", 12.5f, dim, top = 6, bottom = 4)
        if (BuildConfig.PLAY_STORE) text(t, "Confirmation before sending to AI is required in the Google Play build.", 13f, dim, top = 8)
        else toggle(t, "Confirm before sending", "Shows what will be sent and a token estimate. Nothing leaves the phone until you tap Send.", "confirm")
        toggle(t, "Reuse saved answers", "Asking the same thing twice costs zero tokens.", "cache")
        toggle(t, "Remember contacts", "Short notes per chat. Adds a few tokens per reply.", "usemem")

        val s = card("Reply style")
        segmented(s, "Length", listOf("Match chat", "Short", "Fuller"), Store.num(this, "len", 0)) { Store.setNum(this, "len", it) }
        segmented(s, "Emoji", listOf("Match me", "None", "More"), Store.num(this, "emoji", 0)) { Store.setNum(this, "emoji", it) }
        field(s, "Reply language (empty follows the chat)", "Auto", Store.str(this, "lang")) { Store.setStr(this, "lang", it) }
        field(s, "Translate tool target", "English", Store.str(this, "tr_lang", "English")) { Store.setStr(this, "tr_lang", it) }

        val cm = card("Custom mode", "Your own mode on the keyboard. Describe who you are texting and how replies should sound.")
        field(cm, "Name", "Landlord", Store.str(this, "custom_name")) { Store.setStr(this, "custom_name", it.take(12)) }
        field(cm, "Instruction", "Texting my landlord. Firm, polite, always mention dates.", Store.str(this, "custom_brief"), 3) { Store.setStr(this, "custom_brief", it.take(400)) }

        val oc = card("Open in Claude app", "The Open in Claude button on the keyboard copies your recent messages and opens the Claude app with them. Subtext sends nothing itself and uses no API tokens. The Claude app follows your Claude plan.")
        val ocLabel = text(oc, "", 12.5f, dim, top = 4, bottom = 2)
        fun showN(n: Int) { ocLabel.text = "Messages to copy: $n" }
        showN(Store.num(this, "export_n", 50).coerceIn(10, 150))
        oc.addView(android.widget.SeekBar(this).apply {
            max = 14
            progress = (Store.num(this@MainActivity, "export_n", 50).coerceIn(10, 150) - 10) / 10
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar?, v: Int, user: Boolean) { Store.setNum(this@MainActivity, "export_n", 10 + v * 10); showN(10 + v * 10) }
                override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
            })
        }, LinearLayout.LayoutParams(-1, -2))
        text(oc, "More messages take longer to collect: about a second per screen of chat.", 12f, dim, top = 2)
        field(oc, "Message placed above the chat", DEFAULT_INTRO, Store.str(this, "export_intro", DEFAULT_INTRO), 2) { Store.setStr(this, "export_intro", it) }
        toggle(oc, "Send straight into Claude", "Off: Subtext only copies the chat and opens Claude, and you paste.", "export_share")
        link(oc, "Get the Claude app", "https://play.google.com/store/apps/details?id=com.anthropic.claude")

        val g = card("GIF search", "GIFs come from GIPHY. Their API key is free.")
        val gHas = Store.secretOf(this, "giphy").isNotEmpty()
        if (!gHas) steps(g, listOf(
            "Open GIPHY Developers and sign in or create an account.",
            "Tap Create an App and choose API, not SDK.",
            "Name the app, for example Subtext, and agree to the terms.",
            "Copy the API key and paste it below."
        ))
        link(g, "Get a GIPHY API key", "https://developers.giphy.com/dashboard/")
        text(g, "", 4f, dim)
        text(g, if (Store.secretOf(this, "giphy").isNotEmpty()) "● Key saved" else "● No key yet", 13f, if (Store.secretOf(this, "giphy").isNotEmpty()) ok else amber, true)
        val gf = field(g, "", "GIPHY API key", "", secret = true)
        button(g, "Save GIPHY key", true) { val k = gf.text.toString().trim(); if (k.isNotEmpty()) { Store.setSecret(this, "giphy", k); render(false) } }
    }

    // ------------------------------------------------------------------ Typing

    private fun typing() {
        val th = card("Theme")
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val current = Store.skin(this).id
        for (sk in Skin.all) {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(sk.bg, sk.bg2)).apply {
                    cornerRadius = dp(14).toFloat()
                    setStroke(dp(2), if (sk.id == current) pink else line)
                }
                setPadding(dp(6), dp(12), dp(6), dp(10))
                setOnClickListener { Store.setStr(this@MainActivity, "skin", sk.id); render(false) }
            }
            val keysRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
            for (i in 0 until 3) keysRow.addView(View(this).apply { background = fill(if (i == 2) pink else sk.key, 4) },
                LinearLayout.LayoutParams(dp(14), dp(16)).apply { marginStart = dp(2); marginEnd = dp(2) })
            box.addView(keysRow)
            box.addView(TextView(this).apply { text = sk.name; textSize = 12f; setTextColor(sk.text); gravity = Gravity.CENTER; setPadding(0, dp(8), 0, 0) })
            row.addView(box, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        }
        th.addView(row)

        val ck = card("Autocorrect check", "Type a few words with typos here. The lines below show what autocorrect did and why. If something looks wrong, send a screenshot of this card.")
        val status = TextView(this).apply { textSize = 13f; setTextColor(Color.WHITE); setLineSpacing(dp(3).toFloat(), 1f) }
        fun showStatus() {
            status.text = "Autocorrect: " + Diag.field +
                "\nDictionary: " + (if (Glide.ready) NumberFormat.getIntegerInstance().format(Glide.size) + " words loaded" else "not loaded yet, open the keyboard once") +
                "\nPhone spell checker: " + Diag.spell +
                "\nLast word: " + Diag.last.ifEmpty { "type a word, then press space" }
        }
        field(ck, "", "Try: i shlud definately recieve teh mesage tommorow", "", 2) { status.postDelayed({ showStatus() }, 120) }
        ck.addView(status, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
        showStatus()
        toggle(ck, "Four dots fix the whole message", "Type .... and Subtext reads the whole message. It fixes typos, names and real words that are the wrong ones, like go for to. One tap undoes it.", "fixall")

        val tc = card("Teach Subtext", "Paste messages you wrote, or a list of names and words. Subtext learns your names, your words and the words you use together. It all stays on this phone.")
        val tf = field(tc, "", "Names, places, slang, or a few old messages", "", 3) { }
        button(tc, "Teach", true) {
            val s = tf.text.toString()
            if (s.isBlank()) return@button
            if (!Glide.ready) { android.widget.Toast.makeText(this, "Open the keyboard once first, so the dictionary loads.", android.widget.Toast.LENGTH_LONG).show(); return@button }
            val r = Teach.read(s)
            val nm = LinkedHashMap(Store.userNames(this))
            for (x in r.names) nm[x.lowercase()] = x
            Store.setUserNames(this, nm); Proper.setMine(nm)
            val uw = Store.userWords(this)
            for (w in r.words) uw[w] = maxOf(uw[w] ?: 0, Fixer.KEEP)
            Store.setUserWords(this, uw); Store.setNum(this, "words_rev", Store.num(this, "words_rev", 0) + 1)
            for ((x, y) in r.pairs) Pairs.learn(x, y)
            Store.setUserPairs(this, Pairs.mineSnapshot())
            android.widget.Toast.makeText(this, "Learned ${r.names.size} names, ${r.words.size} words and ${r.pairs.size} word pairs.", android.widget.Toast.LENGTH_LONG).show()
            render(false)
        }
        val myNames = Store.userNames(this)
        if (myNames.isNotEmpty()) {
            text(tc, "Names learned. Tap one to remove it.", 12.5f, dim, top = 10, bottom = 5)
            var rowN: LinearLayout? = null
            for ((n, e) in myNames.entries.reversed().take(60).withIndex()) {
                if (n % 3 == 0) { rowN = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }; tc.addView(rowN, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) }) }
                rowN!!.addView(TextView(this).apply {
                    text = "${e.value}  ✕"
                    textSize = 13.5f
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setTextColor(Color.WHITE)
                    background = fill(raised, 12)
                    setPadding(dp(8), dp(9), dp(8), dp(9))
                    setOnClickListener { val m = LinkedHashMap(myNames); m.remove(e.key); Store.setUserNames(this@MainActivity, m); Proper.setMine(m); render(false) }
                }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
            }
        }

        val words = Store.userWords(this)
        val keepList = words.filter { it.value >= Fixer.KEEP }.keys.sorted()
        val kl = card("Keep list", "Spellings autocorrect leaves alone. A word lands here when you tap your quoted word in the strip, or undo the same correction three times. Tap a word to remove it.")
        if (keepList.isEmpty()) text(kl, "Empty. Autocorrect checks every word.", 13.5f, dim)
        fun saveWords() { Store.setUserWords(this, words); Store.setNum(this, "words_rev", Store.num(this, "words_rev", 0) + 1); render(false) }
        var rowL: LinearLayout? = null
        for ((n, w) in keepList.withIndex()) {
            if (n % 3 == 0) { rowL = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }; kl.addView(rowL, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) }) }
            rowL!!.addView(TextView(this).apply {
                text = "$w  ✕"
                textSize = 13.5f
                gravity = Gravity.CENTER
                maxLines = 1
                setTextColor(Color.WHITE)
                background = fill(raised, 12)
                setPadding(dp(8), dp(9), dp(8), dp(9))
                setOnClickListener { words.remove(w); saveWords() }
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(6) })
        }
        if (keepList.isNotEmpty()) button(kl, "Clear the keep list") { words.entries.removeAll { it.value >= Fixer.KEEP }; saveWords() }

        val k = card("Keys", "Slide across letters to type a word. Hold a key for accents. Slide on space to move the cursor. Slide left from backspace to delete whole words. Hold space to switch keyboards. Tap ✦ to flip between word suggestions and AI actions. Tap 📋 to paste, hold it for clipboard history.")
        val hLabel = text(k, "", 12.5f, dim, top = 10, bottom = 5)
        val preview = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM }
        val mock = ArrayList<View>()
        for (ch in "qwerty") {
            val v = TextView(this).apply { text = ch.toString(); textSize = 18f; gravity = Gravity.CENTER; setTextColor(Color.WHITE); background = fill(raised, 7) }
            mock.add(v)
            preview.addView(v, LinearLayout.LayoutParams(0, dp(46), 1f).apply { marginEnd = dp(5) })
        }
        fun showH(h: Int) {
            hLabel.text = "Key height: $h" + (if (h <= 40) "  ·  compact" else if (h >= 56) "  ·  tall" else "")
            for (v in mock) { v.layoutParams = (v.layoutParams as LinearLayout.LayoutParams).apply { height = dp(h - 8) }; v.requestLayout() }
        }
        val bar = android.widget.SeekBar(this).apply {
            max = 28
            progress = Store.num(this@MainActivity, "keyh", 46).coerceIn(36, 64) - 36
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar?, v: Int, user: Boolean) { Store.setNum(this@MainActivity, "keyh", v + 36); showH(v + 36) }
                override fun onStartTrackingTouch(sb: android.widget.SeekBar?) {}
                override fun onStopTrackingTouch(sb: android.widget.SeekBar?) {}
            })
        }
        k.addView(bar, LinearLayout.LayoutParams(-1, -2))
        k.addView(preview, LinearLayout.LayoutParams(-1, dp(60)).apply { topMargin = dp(6) })
        showH(Store.num(this, "keyh", 46).coerceIn(36, 64))
        text(k, "Drag to resize. Hold ✦ on the keyboard to resize without leaving your chat.", 12.5f, dim, top = 4)
        segmented(k, "One-handed mode", listOf("Off", "Left", "Right"), Store.num(this, "onehand", 0)) { Store.setNum(this, "onehand", it) }
        segmented(k, "Space under the keyboard", listOf("None", "Small", "Large"), Store.num(this, "gap2", 0)) { Store.setNum(this, "gap2", it) }
        k.addView(View(this), LinearLayout.LayoutParams(-1, dp(8)))
        toggle(k, "Slide to type", "", "glide")
        toggle(k, "Word suggestions", "Learns the words you use most.", "words")
        toggle(k, "Autocorrect", "Uses where your finger landed, the words around it, and 116,000 words. Backspace undoes a fix.", "autofix")
        toggle(k, "Respect apps that turn off suggestions", "Off: autocorrect works in every chat app. On: apps that ask for no suggestions get none.", "respectapps", false)
        toggle(k, "Next-word suggestions", "Guesses your next word from the one before. Learns your own phrases.", "predict")
        toggle(k, "Use Android's spell checker", "Asks the phone's built-in spell checker too. Keeps names and rare words it knows, and offers fixes.", "syscheck")
        toggle(k, "Hinglish", "20,000 Hindi words typed in English letters. Subtext follows the language of each message.", "hinglish")
        toggle(k, "Capital letters on names", "Names, places, brands and festivals: dubai becomes Dubai. Learns the people you chat with.", "names")
        text(k, "Word data: wordfreq, OpenSubtitles, Tatoeba, Google Dakshina, AI4Bharat Aksharantar, Wikidata, GeoNames.", 12f, dim, top = 4)
        toggle(k, "Number row", "", "numrow", false)
        segmented(k, "Hold a letter key for", listOf("Nothing", "Accents", "Numbers + symbols"), Store.num(this, "hold", 1)) { Store.setNum(this, "hold", it) }
        text(k, "Accents: é, ñ, ç and others. Numbers + symbols: 1 to 0 on the top row, @ # $ and more below, plus accents.", 12.5f, dim, top = 4)
        toggle(k, "Capital letters on keys", "Off: keys show small letters, and capitals while shift is on.", "capkeys", false)
        toggle(k, "Show hints on keys", "Small corner labels for what a hold gives.", "hints", false)
        toggle(k, "Letter popups", "", "popups")
        segmented(k, "Vibration on key press", listOf("Off", "Soft", "Medium", "Strong"), Store.haptic(this)) { Store.setNum(this, "haptic", it) }
        segmented(k, "Hold delay for accents and symbols", listOf("Short", "Normal", "Long"), Store.num(this, "holdms", 1)) { Store.setNum(this, "holdms", it) }
        k.addView(View(this), LinearLayout.LayoutParams(-1, dp(8)))
        toggle(k, "Back to letters after a symbol and space", "", "symback")
        toggle(k, "Sound on key press", "", "sound", false)

        if (!BuildConfig.PLAY_STORE) {
        val oc = card("One-tap codes", "When a verification code arrives, it shows above the keys. Tap it to fill the box. Codes stay on this phone, never go to the AI, and are forgotten after 10 minutes.")
        toggle(oc, "Show codes from SMS and notifications", "", "otp")
        val smsOk = SmsCodes.allowed(this)
        val notifOk = notifOn()
        text(oc, (if (smsOk) "● " else "○ ") + "SMS codes" + (if (smsOk) ": on" else ": needs SMS access"), 13.5f, if (smsOk) ok else amber, true, top = 8)
        if (!smsOk) button(oc, "Allow SMS access", true) { requestPermissions(arrayOf(android.Manifest.permission.READ_SMS), 41) }
        text(oc, (if (notifOk) "● " else "○ ") + "Codes from apps and email" + (if (notifOk) ": on" else ": needs notification access"), 13.5f, if (notifOk) ok else amber, true, top = 10)
        if (!notifOk) {
            button(oc, "Allow notification access") { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
            text(oc, "Blocked as a restricted setting? Use Allow restricted settings in App info, as with the chat reader.", 12f, dim, top = 4)
        }
        text(oc, "Android 15 and later hide codes inside notifications from other apps, and Android 17 delays some SMS codes. If a code does not show, copy it. In a number box it appears above the keys, ready to paste.", 12f, dim, top = 8)

        val sc = card("Recent screenshot", "Take a screenshot, open a chat, and it shows above the keys for 10 minutes. Tap Paste to add it. With text already typed, tap the small thumbnail next to 📋, or hold it to dismiss. It stays on this phone until you do.")
        toggle(sc, "Offer my latest screenshot", "", "shots")
        val photos = Shots.access(this)
        photosSeen = photos
        text(sc, when (photos) {
            Shots.Access.ALL -> "● Photo access: on"
            Shots.Access.SOME -> "○ Only the photos you picked. New screenshots stay hidden."
            Shots.Access.NONE -> "○ Photo access: off"
        }, 13.5f, if (photos == Shots.Access.ALL) ok else amber, true, top = 8)
        if (photos == Shots.Access.ALL) {
            val found = text(sc, "Looking for a recent screenshot…", 12.5f, dim, top = 6)
            io.execute {
                val s = Shots.latest(this)
                val line = if (s == null) "No screenshot in the last 10 minutes. Take one, then open this tab again."
                    else "Found your screenshot from " + ((System.currentTimeMillis() - s.at) / 60000).coerceAtLeast(0) + " min ago. The keyboard offers it now."
                runOnUiThread { found.text = line }
            }
        } else {
            button(sc, if (photos == Shots.Access.SOME) "Open the photo setting" else "Allow photo access", true) { askPhotos() }
            text(sc, if (photos == Shots.Access.SOME) "Tap Permissions, then Photos and videos, then Always allow all."
                else "Choose Allow all. With Select photos, Android hides every new screenshot from Subtext. Subtext looks only for screenshots from the last 10 minutes.", 12.5f, dim, top = 6)
        }

        }
        val sn = card("Snippets", "Saved lines you send often. One per line. Open them from the ⋯ menu on the keyboard. They use no tokens.")
        field(sn, "", "On my way\nCall you in 5\nMy address is …", Store.str(this, "snippets"), 4) { Store.setStr(this, "snippets", it) }

        val cl = card("Clipboard")
        toggle(cl, "Clipboard history", "Keeps the last 25 things you copy, on this phone only. Skips password fields.", "cliphist")
        button(cl, "Clear clipboard history") { Store.clearClips(this); toast("Cleared.") }
    }

    // ------------------------------------------------------------------ You

    private fun you() {
        val a = card("About me", "Facts the AI may use in replies, so it stops leaving blanks. Example: Sam, 27, designer in Dubai, into padel and coffee.")
        field(a, "", "A few facts about you", Store.str(this, "about"), 3) { Store.setStr(this, "about", it.take(300)) }

        val w = card("Welcome tour", "How replies and four dots work, plus theme and size on a keyboard you type on.")
        button(w, "Show the tour again") { Store.setNum(this, "tour_page", 0); startTour() }

        val v = card("My Voice", "Replies copy your texting style. Subtext collects your own messages from chats it reads. Edit the samples here, one per line.")
        toggle(v, "Learn from my sent messages", "", "learn")
        val vf = field(v, "", "lol ok bet\nwhat time u free", Store.voice(this).joinToString("\n"), 5)
        button(v, "Save samples", true) { Store.setVoice(this, vf.text.toString().lines()); toast("Saved.") }
        button(v, "Clear samples") { Store.setVoice(this, emptyList()); render(false) }

        val m = card("Contact memory", "Notes per chat: names, inside jokes, plans. Tap one to delete it.")
        val all = Store.memories(this)
        if (all.isEmpty()) text(m, "No notes yet.", 13.5f, dim)
        for ((key, value) in all) {
            val t = TextView(this).apply {
                text = key.substringAfter('|') + "\n" + value
                textSize = 13f
                setTextColor(Color.WHITE)
                background = fill(raised, 12)
                setPadding(dp(13), dp(11), dp(13), dp(11))
                setOnClickListener {
                    AlertDialog.Builder(this@MainActivity).setMessage("Delete notes for this contact?")
                        .setPositiveButton("Delete") { _, _ -> Store.setMemory(this@MainActivity, key, ""); render(false) }
                        .setNegativeButton("Cancel", null).show()
                }
            }
            m.addView(t, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
        }
        if (all.isNotEmpty()) button(m, "Clear all memory") {
            AlertDialog.Builder(this).setMessage("Delete all contact notes?")
                .setPositiveButton("Delete") { _, _ -> Store.clearMemories(this); render(false) }
                .setNegativeButton("Cancel", null).show()
        }

        val pr = card("Privacy")
        text(pr, if (BuildConfig.PLAY_STORE) "This Play build does not read your screen, SMS, notifications, or photo library. It sends explicitly shared or pasted chat content and relevant draft/context to your chosen AI provider only when you confirm. GIF searches go to GIPHY. Local typing, clipboard and settings stay on your device unless included in an AI request. Suggestions are drafts; you decide what gets sent." else "Subtext has no server. It reads the screen only when you tap an AI button, such as Reply, Decode or Starters, or Open in Claude. The chat text goes to the AI provider you picked, with your key, and nowhere else. GIF searches go to GIPHY. Subtext stays off in password fields and in the banking and password apps it recognises. One-tap codes from SMS and notifications are read on the phone, kept in memory for 10 minutes at most, and never sent anywhere. Suggestions are drafts. You decide what gets sent.\n\nWord lists: wordfreq, CC BY-SA 4.0. IB-Emper hinglish-translit-v2, CC BY 4.0. Emoji list: Unicode.", 13f, dim)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, perms, results)
        if (code == 42) {
            if (Shots.allowed(this)) toast("Done. Your next screenshot shows above the keys.")
            else if (Shots.access(this) == Shots.Access.SOME || !shouldShowRequestPermissionRationale(Shots.permission)) photoSettings()
            showAccess()
        }
        if (code == 43) {
            showAccess()
            if (Store.flag(this, "otp") && !notifOn()) { toast("Now switch on Subtext in this list"); open(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        }
        if (code == 41) {
            val asked = perms.firstOrNull() ?: return
            if (results.firstOrNull() != PackageManager.PERMISSION_GRANTED && !shouldShowRequestPermissionRationale(asked))
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
            showAccess()
        }
    }

    override fun onDestroy() { io.shutdown(); super.onDestroy() }
}
