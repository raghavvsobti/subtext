package app.subtext

import android.content.ClipboardManager
import android.content.ClipDescription
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.inputmethod.InputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.util.concurrent.Executors

const val DEFAULT_INTRO = "Here is a chat I'm in. Help me understand it and suggest what I should reply."

class SubtextIME : InputMethodService() {
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    private var skin = Skin.all[0]
    private val bg get() = skin.bg
    private val warn = 0xFFF59E0B.toInt()
    private val bad = 0xFFF87171.toInt()
    private val good = 0xFF34D399.toInt()
    private val ink = 0xFF101216.toInt()

    private var root: LinearLayout? = null
    private lateinit var aiBox: LinearLayout
    private lateinit var chipRow: LinearLayout
    private lateinit var chipScroll: HorizontalScrollView
    private lateinit var findRow: LinearLayout
    private lateinit var findScroll: HorizontalScrollView
    private lateinit var toolRow: LinearLayout
    private lateinit var toolScroll: HorizontalScrollView
    private lateinit var actionRow: LinearLayout
    private lateinit var status: TextView
    private lateinit var cardScroll: HorizontalScrollView
    private lateinit var cardRow: LinearLayout
    private lateinit var wordRow: LinearLayout
    private lateinit var barToggle: TextView
    private lateinit var wordsBox: LinearLayout
    private lateinit var actionScroll: HorizontalScrollView
    private var forceActions = false
    private var hasWords = false
    private lateinit var keyBox: LinearLayout
    private lateinit var heatBtn: TextView

    private enum class Board { LETTERS, SYM1, SYM2, EMOJI, NUM }
    private var board = Board.LETTERS
    private var shift = 0 // 0 off, 1 next letter, 2 caps lock
    private var keys: KeysView? = null
    private var lastFix: Triple<String, String, String>? = null
    private var fixOk = true
    private val wordSlots = ArrayList<TextView>()
    private var lastGlide: String? = null
    private var glideAlts: List<String> = emptyList()
    private var pendingSpace = false
    private var wordsOn = true
    private var userWords = HashMap<String, Int>()
    private var wordsDirty = false
    private var lastSpaceAt = 0L
    private var otpShown: Otp.Code? = null
    /** The correction space will apply to the word being typed: (typed, fix). Shown in the strip before it happens. */
    private var pendFix: Pair<String, String>? = null
    /** Set in number, phone and date boxes, which get a dial pad and nothing else. */
    private var pad: NumPad.Type? = null
    private val numericField get() = pad != null
    /** When the keyboard last changed the text itself. Later cursor moves come from the app or the user's finger. */
    private var ownAt = 0L
    private fun mark() { ownAt = android.os.SystemClock.uptimeMillis() }

    // The newest screenshot, offered in the strip for a few minutes.
    private var shot: Shots.Shot? = null
    private var shotThumb: android.graphics.Bitmap? = null
    private var shotShown = false
    /** Set when screenshots are on but Android keeps the photos closed. The row then says so, once a day. */
    private var askPhotos = false
    private var askShown = false
    /** Small thumbnail beside the paste button, for when the box already holds text. */
    private var shotBtn: android.widget.ImageView? = null
    private var shotWatching = false
    private val shotObserver = object : android.database.ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { main.removeCallbacks(shotScan); main.postDelayed(shotScan, 500) }
    }
    private val shotScan = Runnable { scanShots() }

    // Finger positions of the letters in the word being typed.
    private val tapX = ArrayList<Float>()
    private val tapY = ArrayList<Float>()
    private var pendingTap: Pair<Float, Float>? = null
    private var pairsDirty = false

    // Android's own spell checker: its verdict per word, filled in the background as you type.
    private var spell: android.view.textservice.SpellCheckerSession? = null
    private val spellSeq = HashMap<Int, String>()
    private var spellNext = 1
    private val spellCache = object : LinkedHashMap<String, Pair<Boolean, String?>>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<Boolean, String?>>?) = size > 400
    }
    /** A spell-checker fix for the word just typed, offered in the strip: (typed word, fix). */
    private var sysSuggest: Pair<String, String>? = null
    // The phone's spell checker is believed only after it calls a real word right and a nonsense word wrong.
    private var spellSaysHello: Boolean? = null
    private var spellSaysJunk: Boolean? = null
    private val spellTrust get() = spellSaysHello == true && spellSaysJunk == false
    private var wordsLoading = false
    private var dictError: String? = null
    /** How often each correction was undone with backspace. Three times and the word is kept. */
    private val undone = HashMap<String, Int>()
    private var wordsRev = -1
    private var lastWhy = ""
    private val spellLater = Runnable { prefix().takeIf { it.length >= 3 }?.let { spellAsk(it) } }
    private val smsObserver = object : android.database.ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { io.execute { SmsCodes.scan(this@SubtextIME) } }
    }
    private var smsWatching = false
    private var lastShiftAt = 0L

    private var mode = Mode.AUTO
    private var heat = 2
    private var secure = false
    private var lastPkg: String? = null
    private var req = 0
    private var busy = false
    /** Answers already paid for. The same request gets the stored answer, at zero tokens. */
    private val cache = object : LinkedHashMap<String, JSONObject>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, JSONObject>?) = size > 16
    }

    private fun dp(v: Float): Int = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics).toInt()

    private fun rounded(color: Int, radius: Float = 8f, stroke: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
            if (stroke != 0) setStroke(dp(1.2f), stroke)
        }

    private fun pressable(color: Int, radius: Float = 8f): StateListDrawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_pressed), rounded(skin.down, radius))
        addState(intArrayOf(), rounded(color, radius))
    }

    private fun blend(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = (((a shr shift) and 0xFF) * (1 - t) + ((b shr shift) and 0xFF) * t).toInt() and 0xFF
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun glow(color: Int, radius: Float): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(blend(color, Color.WHITE, 0.22f), color)).apply { cornerRadius = dp(radius).toFloat() }

    /** Mode colors are tuned for dark themes. On the light theme text uses the theme ink instead. */
    private fun tint(c: Int) = if (skin.light) blend(c, Color.BLACK, 0.35f) else c

    // ------------------------------------------------------------------ lifecycle

    override fun onCreateInputView(): View {
        skin = Store.skin(this)
        mode = Store.mode(this)
        if (mode == Mode.CUSTOM && Store.str(this, "custom_brief").isBlank()) mode = Mode.AUTO
        heat = Store.heat(this)
        // Drop typos learned by older versions: unknown words seen only once or twice.
        userWords = Store.userWords(this)
        wordsRev = Store.num(this, "words_rev", 0)

        val r = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(skin.bg, skin.bg2))
            setPadding(dp(3f), dp(5f), dp(3f), gapPx())
            clipChildren = false
            clipToPadding = false
        }

        aiBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        r.addView(aiBox, LinearLayout.LayoutParams(-1, -2))

        actionRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        chipRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        chipScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; visibility = View.GONE; addView(chipRow) }

        toolRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        toolScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; visibility = View.GONE; addView(toolRow) }

        status = TextView(this).apply {
            setTextColor(skin.dim)
            textSize = 12f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            visibility = View.GONE
            setPadding(dp(9f), dp(3f), dp(9f), dp(5f))
        }
        aiBox.addView(status, LinearLayout.LayoutParams(-1, -2))

        cardRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        cardScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; visibility = View.GONE; addView(cardRow) }
        aiBox.addView(cardScroll, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(4f) })
        findRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        findScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; visibility = View.GONE; addView(findRow) }
        aiBox.addView(findScroll, LinearLayout.LayoutParams(-1, dp(50f)))
        aiBox.addView(chipScroll, LinearLayout.LayoutParams(-1, dp(40f)))
        aiBox.addView(toolScroll, LinearLayout.LayoutParams(-1, dp(40f)))

        wordRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        barToggle = TextView(this).apply {
            text = "✦"
            textSize = 15f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            background = pressable(Color.TRANSPARENT, 8f)
            setOnClickListener { tick(it); forceActions = !forceActions; refreshStrip() }
            setOnLongClickListener { it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); sizeCard(); true }
        }
        wordRow.addView(barToggle, LinearLayout.LayoutParams(dp(38f), -1))
        wordRow.addView(android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_gear)
            setColorFilter(skin.dim)
            val side = dp(6f); val top = dp(11f)
            setPadding(side, top, side, top)
            background = pressable(Color.TRANSPARENT, 8f)
            contentDescription = "Open Subtext settings"
            setOnClickListener { tick(it); openApp() }
        }, LinearLayout.LayoutParams(dp(32f), -1))
        wordsBox = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        wordSlots.clear()
        for (i in 0 until 3) {
            val t = TextView(this).apply {
                textSize = 15.5f
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(skin.text)
                background = pressable(Color.TRANSPARENT, 8f)
                setOnClickListener { v -> if (text.isNotEmpty()) { tick(v); pickWord(i) } }
            }
            wordSlots.add(t)
            wordsBox.addView(t, LinearLayout.LayoutParams(0, -1, 1f))
            if (i < 2) wordsBox.addView(View(this).apply { setBackgroundColor((skin.dim and 0x00FFFFFF) or 0x40000000) },
                LinearLayout.LayoutParams(dp(1f), dp(18f)).apply { gravity = Gravity.CENTER_VERTICAL })
        }
        actionScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(actionRow, FrameLayout.LayoutParams(-2, -1)) }
        val holder = FrameLayout(this)
        holder.addView(wordsBox, FrameLayout.LayoutParams(-1, -1))
        holder.addView(actionScroll, FrameLayout.LayoutParams(-1, -1))
        wordRow.addView(holder, LinearLayout.LayoutParams(0, -1, 1f))
        shotBtn = android.widget.ImageView(this).apply {
            visibility = View.GONE
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            background = rounded(skin.key, 7f, tint(mode.color))
            clipToOutline = true
            val pad = dp(1.5f)
            setPadding(pad, pad, pad, pad)
            contentDescription = "Paste latest screenshot. Hold to dismiss."
            setOnClickListener { tick(it); shotReady()?.let { s -> pasteShot(s) } ?: showWords() }
            setOnLongClickListener { it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); shot?.let { s -> shotDone(s) }; true }
        }
        wordRow.addView(shotBtn, LinearLayout.LayoutParams(dp(34f), dp(34f)).apply { marginStart = dp(4f) })
        wordRow.addView(TextView(this).apply {
            text = "📋"
            textSize = 16f
            gravity = Gravity.CENTER
            background = pressable(Color.TRANSPARENT, 8f)
            setOnClickListener { tick(it); paste() }
            setOnLongClickListener { it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); Store.setNum(this@SubtextIME, "media_tab", 2); board = Board.EMOJI; buildKeys(); true }
        }, LinearLayout.LayoutParams(dp(40f), -1))
        r.addView(wordRow, LinearLayout.LayoutParams(-1, dp(42f)))

        keyBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; clipChildren = false; clipToPadding = false }
        r.addView(keyBox, LinearLayout.LayoutParams(-1, -2))

        loadWords()
        Otp.onNew = { main.post { if (root != null) { applyBar(); showWords() } } }

        root = r
        buildChips()
        buildTools()
        buildActions()
        buildKeys()
        applyBar()
        idleStatus()
        return r
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        if (root == null) return
        if (Store.skin(this).id != skin.id) { setInputView(onCreateInputView()) }
        root?.setPadding(dp(3f), dp(5f), dp(3f), gapPx())
        if (Store.num(this, "words_rev", 0) != wordsRev) {
            userWords = Store.userWords(this)
            wordsRev = Store.num(this, "words_rev", 0)
            wordsDirty = false
        }
        loadWords()
        spellOpen()
        clearTaps()
        sysSuggest = null
        if (Store.flag(this, "otp")) OtpListener.wake(this)
        if (Store.flag(this, "shots")) {
            if (Shots.allowed(this)) {
                askPhotos = false
                if (!Store.flag(this, "shots_had", false)) Store.setFlag(this, "shots_had", true)
                if (Store.flag(this, "shots_quiet", false)) Store.setFlag(this, "shots_quiet", false)
                // Watch first, then look, so a screenshot saved in between is not missed.
                if (!shotWatching) try {
                    contentResolver.registerContentObserver(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, shotObserver)
                    shotWatching = true
                } catch (e: Exception) { }
                scanShots()
                // The phone is often still saving the picture when the keyboard opens.
                main.removeCallbacks(shotScan)
                main.postDelayed(shotScan, 1500)
            } else askForPhotos()
        }
        if (Store.flag(this, "otp") && SmsCodes.allowed(this)) {
            io.execute { SmsCodes.scan(this) }
            if (!smsWatching) try {
                contentResolver.registerContentObserver(android.net.Uri.parse("content://sms"), true, smsObserver)
                smsWatching = true
            } catch (e: Exception) { }
        }
        forceActions = false
        Fixer.reset()
        val t = info?.inputType ?: 0
        val cls = t and InputType.TYPE_MASK_CLASS
        val v = t and InputType.TYPE_MASK_VARIATION
        secure = (cls == InputType.TYPE_CLASS_TEXT && (v == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                v == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD || v == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) ||
                (cls == InputType.TYPE_CLASS_NUMBER && v == InputType.TYPE_NUMBER_VARIATION_PASSWORD)

        val pkg = info?.packageName
        if (pkg != lastPkg) { lastPkg = pkg; clearCards() }
        // Many chat apps flag their box "no suggestions". Subtext corrects there anyway unless told to respect it.
        val textLike = cls == InputType.TYPE_CLASS_TEXT || t == InputType.TYPE_NULL
        fixOk = Store.flag(this, "autofix") && !secure && textLike &&
                (!Store.flag(this, "respectapps", false) || (t and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) == 0) &&
                v != InputType.TYPE_TEXT_VARIATION_FILTER && v != InputType.TYPE_TEXT_VARIATION_PHONETIC &&
                v != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS && v != InputType.TYPE_TEXT_VARIATION_URI &&
                v != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
        Diag.field = when {
            fixOk -> "ON in this box"
            !Store.flag(this, "autofix") -> "OFF: switched off in Typing settings"
            secure -> "OFF: this is a password box"
            !textLike -> "OFF: this is a number or date box"
            Store.flag(this, "respectapps", false) && (t and InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS) != 0 -> "OFF: this app asked for no suggestions, and your setting respects that"
            else -> "OFF: this is an email, web address or search-filter box"
        }
        lastFix = null
        lastGlide = null
        pendingSpace = false
        // Some apps restart the box after every emoji. The search stays open then.
        if (!restarting && gifSearch != null) { gifSearch = null; clearCards() }
        MediaPanel.expanded = false
        wordsOn = Store.flag(this, "words") && !secure && (cls == InputType.TYPE_CLASS_TEXT || t == InputType.TYPE_NULL) &&
                v != InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS && v != InputType.TYPE_TEXT_VARIATION_URI &&
                v != InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS
        pad = NumPad.typeFor(t)
        padRow = false
        board = if (numericField) Board.NUM else Board.LETTERS
        if (shift != 2) shift = 0
        buildChips()
        buildKeys()
        updateCaps()
        applyBar()
        idleStatus()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        if (wordsDirty) { wordsDirty = false; Store.setUserWords(this, userWords) }
        if (shotWatching) { try { contentResolver.unregisterContentObserver(shotObserver) } catch (e: Exception) { }; shotWatching = false; main.removeCallbacks(shotScan) }
        askPhotos = false
        if (langDirty) { langDirty = false; Store.setStr(this, "hindi_prior", langNow.toString()) }
        if (pairsDirty) { pairsDirty = false; Store.setUserPairs(this, Pairs.mineSnapshot()) }
        if (smsWatching) { try { contentResolver.unregisterContentObserver(smsObserver) } catch (e: Exception) { }; smsWatching = false }
    }

    override fun onUpdateSelection(oss: Int, ose: Int, nss: Int, nse: Int, cs: Int, ce: Int) {
        super.onUpdateSelection(oss, ose, nss, nse, cs, ce)
        if (root == null) return
        updateCaps()
        // The cursor moved without a key press: the user tapped in the text, or the app cleared the box after sending.
        if (android.os.SystemClock.uptimeMillis() - ownAt > 450) {
            clearTaps()
            lastFix = null; lastGlide = null; pendingSpace = false; sysSuggest = null
            if (numericField) applyBar()   // an emptied box gets its paste offer back
            showWords()
        }
    }

    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        try {
            // Copied while the number pad is open: offer it at once.
            main.post { if (root != null && numericField && isInputViewShown) { applyBar(); showWords() } }
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = cm.primaryClip ?: return@OnPrimaryClipChangedListener
            val sensitive = clip.description?.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) ?: false
            if (sensitive || secure || clip.itemCount == 0) return@OnPrimaryClipChangedListener
            if (clip.description?.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN) == true || clip.description?.hasMimeType(ClipDescription.MIMETYPE_TEXT_HTML) == true)
                clip.getItemAt(0).text?.toString()?.let { Store.addClip(this, it) }
        } catch (e: Exception) { }
    }

    override fun onCreate() {
        super.onCreate()
        (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).addPrimaryClipChangedListener(clipListener)
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onDestroy() {
        io.shutdownNow()
        try { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).removePrimaryClipChangedListener(clipListener) } catch (e: Exception) { }
        if (smsWatching) try { contentResolver.unregisterContentObserver(smsObserver) } catch (e: Exception) { }
        Otp.onNew = null
        if (shotWatching) { try { contentResolver.unregisterContentObserver(shotObserver) } catch (e: Exception) { }; shotWatching = false; main.removeCallbacks(shotScan) }
        try { spell?.close() } catch (e: Exception) { }
        super.onDestroy()
    }

    // ------------------------------------------------------------------ assistant bar

    private fun loadWords() {
        val tag = if (Store.flag(this, "hinglish")) "en+hi" else "en"
        if (Glide.tag == tag || wordsLoading) return
        wordsLoading = true
        // Its own thread: the shared one may be busy waiting for an AI answer.
        Thread {
            try {
                Brain.load(tag) { assets.open(it) }
                Pairs.setMine(Store.userPairs(this))
                Proper.setMine(Store.userNames(this))
                dictError = null
            } catch (e: Throwable) { dictError = e.javaClass.simpleName + " " + (e.message ?: "") }
            main.post {
                wordsLoading = false
                dictError?.let { Diag.field = "Dictionary failed to load: $it"; say("The dictionary failed to load: $it", bad) }
                // Older versions saved some typos as "your words", which then blocked their own correction. Clear them once.
                // Until 4.1 a single backspace after a correction put the word on the keep list for good, so testing
                // autocorrect switched it off word by word. Clear that list once, along with typos saved as "your words".
                if (Glide.ready && !Store.flag(this, "cleaned6", false)) {
                    userWords.entries.removeAll { it.value >= Fixer.KEEP || !Glide.known(it.key) }
                    Store.setUserWords(this, userWords)
                    Store.setFlag(this, "cleaned6", true)
                }
                keys?.glide = glideOk()
                if (root != null) showWords()
            }
        }.start()
    }

    private fun spellOpen() {
        if (spell != null || !Store.flag(this, "syscheck")) return
        try {
            val tsm = getSystemService(Context.TEXT_SERVICES_MANAGER_SERVICE) as android.view.textservice.TextServicesManager
            spell = tsm.newSpellCheckerSession(null, java.util.Locale.US, object : android.view.textservice.SpellCheckerSession.SpellCheckerSessionListener {
                override fun onGetSuggestions(results: Array<out android.view.textservice.SuggestionsInfo>?) { results?.forEach { spellGot(it) } }
                override fun onGetSentenceSuggestions(results: Array<out android.view.textservice.SentenceSuggestionsInfo>?) {
                    results?.forEach { si -> for (i in 0 until si.suggestionsCount) si.getSuggestionsInfoAt(i)?.let { spellGot(it) } }
                }
            }, false)
            Diag.spell = if (spell == null) "none on this phone" else "testing"
            spellAsk("hello")
            spellAsk("qzxvkjw")
        } catch (e: Exception) { spell = null; Diag.spell = "none on this phone" }
    }

    private fun spellAsk(word: String) {
        val w = word.lowercase()
        if (w.length < 3 || spellCache.containsKey(w) || w.any { it !in 'a'..'z' }) return
        val s = spell ?: return
        val seq = spellNext++
        spellSeq[seq] = w
        if (spellSeq.size > 60) spellSeq.keys.sorted().take(30).forEach { spellSeq.remove(it) }
        try { s.getSentenceSuggestions(arrayOf(android.view.textservice.TextInfo(w, 0, seq)), 3) } catch (e: Exception) { }
    }

    private fun spellGot(info: android.view.textservice.SuggestionsInfo) {
        val w = spellSeq.remove(info.sequence) ?: return
        val a = info.suggestionsAttributes
        val valid = (a and android.view.textservice.SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY) != 0
        val typo = (a and android.view.textservice.SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO) != 0
        val top = if (typo && info.suggestionsCount > 0) info.getSuggestionAt(0)?.trim()?.lowercase() else null
        if (w == "hello") spellSaysHello = valid
        if (w == "qzxvkjw") spellSaysJunk = valid
        if (spellSaysHello != null && spellSaysJunk != null)
            Diag.spell = if (spellTrust) "working" else "ignored: it failed the self-test"
        if (w == "hello" || w == "qzxvkjw") return
        spellCache[w] = valid to top?.takeIf { it.isNotEmpty() && it != w }
        if (!spellTrust) return
        // The word was already finished: offer the fix in the strip.
        if (!valid && top != null && sysSuggest == null && lastFix == null && !Glide.known(w)) {
            val before = currentInputConnection?.getTextBeforeCursor(w.length + 2, 0)?.toString()?.lowercase() ?: return
            if (before.endsWith("$w ") && (before.length == w.length + 1 || !before[before.length - w.length - 2].isLetter())) {
                sysSuggest = w to top
                showWords()
            }
        }
    }

    private fun clearTaps() { tapX.clear(); tapY.clear(); pendingTap = null }

    private fun tapsFor(word: String): Glide.Taps? {
        val v = keys ?: return null
        if (tapX.size != word.length) return null
        val (cx, cy) = v.letterCenters()
        return Glide.Taps(tapX.toFloatArray(), tapY.toFloatArray(), cx, cy, v.letterWidth)
    }

    private fun prevWord(head: String): String? = Fixer.prevWord(head)

    /** Extra space under the space bar row. None unless asked for: the keys already carry a 4dp margin. */
    private fun gapPx() = dp(listOf(0f, 10f, 24f)[Store.num(this, "gap2", 0).coerceIn(0, 2)])
    private fun keyH() = Store.num(this, "keyh", 46).coerceIn(36, 64)

    /** Password fields get plain keys only. */
    private fun applyBar() {
        val plain = secure || numericField
        aiBox.visibility = if (plain && gifSearch == null) View.GONE else View.VISIBLE
        // Number and masked boxes still get the one-tap code. Number boxes also get what you last copied.
        val offer = plain && (otpFor() != null || clipFor() != null)
        if (offer && numericField) padRow = true
        wordRow.visibility = if (plain && !offer && !padRow || gifSearch != null) View.GONE else View.VISIBLE
        barToggle.visibility = if (plain) View.GONE else View.VISIBLE
        refreshStrip()
    }

    /** A fresh code worth offering here: the box is empty or nearly so. */
    private class Copied(val text: String, val id: String, val hidden: Boolean)

    /** Set once the offer row has shown in this box, so it does not vanish while you type. */
    private var padRow = false
    private var clipShown: Copied? = null

    /** The last thing copied, when it is recent and fits this number box. Read here, shown here, never stored. */
    private fun clipFor(): Copied? {
        val type = pad ?: return null
        if (board != Board.NUM) return null
        return try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val d = cm.primaryClipDescription ?: return null
            val id = d.timestamp.toString()
            if (d.timestamp > 0 && System.currentTimeMillis() - d.timestamp > 60 * 60 * 1000L) return null
            if (id == Store.str(this, "clip_done")) return null
            val ic = currentInputConnection
            if (!ic?.getTextBeforeCursor(1, 0).isNullOrEmpty() || !ic?.getTextAfterCursor(1, 0).isNullOrEmpty()) return null
            val raw = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString() ?: return null
            val hidden = d.extras?.getBoolean("android.content.extra.IS_SENSITIVE", false) ?: false
            NumPad.fit(type, raw)?.let { Copied(it, id, hidden) }
        } catch (e: Exception) { null }
    }

    /** Types a short code as key presses, so split boxes (one digit per box) fill too. */
    private fun typeDigits(code: String) {
        var d = 0L
        for (ch in code) {
            main.postDelayed({ sendDownUpKeyEvents(android.view.KeyEvent.KEYCODE_0 + (ch - '0')) }, d)
            d += 45
        }
    }

    private fun insertClip(c: Copied) {
        val ic = currentInputConnection ?: return
        if (pad == NumPad.Type.PLAIN && c.text.length in 4..8) typeDigits(c.text) else ic.commitText(c.text, 1)
        main.postDelayed({ applyBar(); showWords() }, 400)
    }

    private fun otpFor(): Otp.Code? {
        if (!Store.flag(this, "otp")) return null
        val c = Otp.fresh() ?: return null
        val before = currentInputConnection?.getTextBeforeCursor(16, 0)?.length ?: 0
        return if (before <= 12) c else null
    }

    /** Three separate days at most for someone who never turned it on. Every day for someone who had it and lost it. The cross ends both. */
    private fun askForPhotos() {
        if (askPhotos || Store.flag(this, "shots_quiet", false)) return
        val today = (System.currentTimeMillis() / 86_400_000L).toInt()
        val n = Store.num(this, "shots_asked", 0)
        if (Store.num(this, "shots_ask_day", 0) == today || n >= 3 && !Store.flag(this, "shots_had", false)) return
        Store.setNum(this, "shots_ask_day", today)
        Store.setNum(this, "shots_asked", n + 1)
        askPhotos = true
    }

    private fun askFits(): Boolean = askPhotos && !secure && !numericField && gifSearch == null && wordsOn && board == Board.LETTERS &&
        !ChatParse.blocked(currentInputEditorInfo?.packageName) &&
        currentInputConnection?.getTextBeforeCursor(1, 0).isNullOrEmpty() && currentInputConnection?.getTextAfterCursor(1, 0).isNullOrEmpty()

    private fun scanShots() {
        if (!Store.flag(this, "shots") || !Shots.allowed(this) || io.isShutdown) return
        io.execute {
            val s = Shots.latest(this)
            val gone = s == null || s.id.toString() == Store.str(this, "shot_done")
            val th = if (gone || s == null) null else if (s.id == shot?.id) shotThumb else Shots.thumb(this, s, 160)
            main.post {
                val before = shot?.id
                shot = if (gone) null else s
                shotThumb = th
                if (root != null && before != shot?.id) showWords()
            }
        }
    }

    /** A recent, unused screenshot that fits this app, whatever is in the box. */
    private fun shotReady(): Shots.Shot? {
        val s = shot ?: return null
        if (secure || numericField || gifSearch != null || !Store.flag(this, "shots")) return null
        if (System.currentTimeMillis() - s.at > Shots.TTL) { shot = null; shotThumb = null; return null }
        return if (ChatParse.blocked(currentInputEditorInfo?.packageName)) null else s
    }

    /** The full-width offer, used only while the box is empty. With text in place the small thumbnail takes over. */
    private fun shotFor(): Shots.Shot? {
        val s = shotReady() ?: return null
        if (!wordsOn || board != Board.LETTERS) return null
        return if (currentInputConnection?.getTextBeforeCursor(1, 0).isNullOrEmpty() &&
            currentInputConnection?.getTextAfterCursor(1, 0).isNullOrEmpty()) s else null
    }

    private fun showShotButton(full: Boolean) {
        val b = shotBtn ?: return
        val on = !full && shotReady() != null
        b.visibility = if (on) View.VISIBLE else View.GONE
        if (!on) return
        val t = shotThumb
        if (t != null) b.setImageBitmap(t) else b.setImageResource(android.R.drawable.ic_menu_gallery)
    }

    private fun shotDone(s: Shots.Shot) {
        Store.setStr(this, "shot_done", s.id.toString())
        shot = null
        shotThumb = null
        showWords()
    }

    /** Hands the screenshot to the chat app. The app shows its own preview before anything is sent. */
    private fun pasteShot(s: Shots.Shot) {
        val pkg = currentInputEditorInfo?.packageName ?: return
        io.execute {
            val f = try { Shots.copy(this, s) } catch (e: Exception) { null }
            main.post {
                if (f == null) { say("That screenshot is no longer available.", warn); shotDone(s); return@post }
                // The person may have switched apps while the picture was copied.
                if (currentInputEditorInfo?.packageName != pkg) return@post
                val mime = when (f.extension) { "png" -> "image/png"; "webp" -> "image/webp"; else -> "image/jpeg" }
                val uri = android.net.Uri.parse("content://app.subtext.gif/" + f.name)
                val ok = currentInputEditorInfo?.contentMimeTypes?.any { ClipDescription.compareMimeTypes(mime, it) } == true
                val sent = ok && try {
                    currentInputConnection?.commitContent(
                        android.view.inputmethod.InputContentInfo(uri, ClipDescription("Screenshot", arrayOf(mime)), null),
                        android.view.inputmethod.InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null) == true
                } catch (e: Exception) { false }
                if (!sent) {
                    // This box takes no pictures: open the same app's own share screen instead.
                    try {
                        val i = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).setPackage(pkg)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        i.clipData = android.content.ClipData.newRawUri("Screenshot", uri)
                        startActivity(i)
                    } catch (e: Exception) { say("This app takes no pictures from a keyboard.", warn); return@post }
                }
                shotDone(s)
            }
        }
    }

    private fun insertOtp(c: Otp.Code) {
        Otp.markUsed(c.code)
        val ic = currentInputConnection ?: return
        val numeric = ((currentInputEditorInfo?.inputType ?: 0) and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_NUMBER
        val empty = ic.getTextBeforeCursor(1, 0).isNullOrEmpty()
        if (numeric && empty) {
            typeDigits(c.code)
        } else ic.commitText(c.code, 1)
        lastFix = null; lastGlide = null; pendingSpace = false
        main.postDelayed({ applyBar(); showWords() }, 400)
    }

    /** The strip shows word suggestions while a word is in progress, and the AI actions the rest of the time. ✦ flips it. */
    private fun refreshStrip() {
        val actions = !secure && !numericField && (forceActions || !hasWords)
        actionScroll.visibility = if (actions) View.VISIBLE else View.GONE
        wordsBox.visibility = if (actions) View.GONE else View.VISIBLE
        barToggle.text = if (actions && hasWords) "Aa" else "✦"
        barToggle.setTextColor(tint(mode.color))
    }

    /** Resize controls, opened by holding ✦. */
    private fun sizeCard() {
        clearCards()
        chipScroll.visibility = View.GONE
        toolScroll.visibility = View.GONE
        val box = cardBox(true, false)
        val title = TextView(this).apply { textSize = 14.5f; setTextColor(skin.text); typeface = Typeface.DEFAULT_BOLD; setPadding(0, 0, 0, dp(8f)) }
        fun label() { title.text = "Keyboard size · key height " + keyH() }
        label()
        box.addView(title)
        val rowV = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(text: String, w: Float, tap: () -> Unit) = rowV.addView(TextView(this).apply {
            this.text = text
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(skin.text)
            background = pressable(skin.key, 10f)
            setOnClickListener { tick(it); tap() }
        }, LinearLayout.LayoutParams(0, dp(40f), w).apply { marginEnd = dp(6f) })
        btn("−", 1f) { Store.setNum(this, "keyh", (keyH() - 2).coerceIn(36, 64)); buildKeys(); label() }
        btn("+", 1f) { Store.setNum(this, "keyh", (keyH() + 2).coerceIn(36, 64)); buildKeys(); label() }
        btn("◀ Left", 1.5f) { Store.setNum(this, "onehand", 1); buildKeys() }
        btn("Full", 1.2f) { Store.setNum(this, "onehand", 0); buildKeys() }
        btn("Right ▶", 1.5f) { Store.setNum(this, "onehand", 2); buildKeys() }
        btn("✕", 0.8f) { clearCards(); idleStatus() }
        box.addView(rowV)
    }

    private fun chip(parent: LinearLayout, label: String, color: Int, on: Boolean, onTap: () -> Unit) {
        val t = TextView(this).apply {
            text = label
            textSize = 13f
            typeface = if (on) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            setTextColor(if (on) ink else tint(color))
            gravity = Gravity.CENTER
            setPadding(dp(13f), 0, dp(13f), 0)
            background = if (on) glow(color, 16f) else rounded(Color.TRANSPARENT, 16f, (tint(color) and 0x00FFFFFF) or 0x70000000)
            setOnClickListener { tick(it); onTap() }
        }
        parent.addView(t, LinearLayout.LayoutParams(-2, dp(32f)).apply { marginStart = dp(3f); marginEnd = dp(3f); topMargin = dp(3f) })
    }

    private fun modeLabel(m: Mode) = if (m == Mode.CUSTOM) Store.str(this, "custom_name").ifBlank { "Custom" } else m.label

    private fun buildChips() {
        chipRow.removeAllViews()
        val hasCustom = Store.str(this, "custom_brief").isNotBlank()
        for (m in Mode.entries) {
            if (m == Mode.CUSTOM && !hasCustom) continue
            chip(chipRow, modeLabel(m), m.color, m == mode) {
                mode = m
                Store.setMode(this, m)
                chipScroll.visibility = View.GONE
                buildChips()
                buildActions()
                keys?.accent = m.color
                applyBar()
            }
        }
    }

    private fun buildTools() {
        toolRow.removeAllViews()
        val c = 0xFFB8C0CC.toInt()
        fun tool(label: String, run: () -> Unit) = chip(toolRow, label, c, false) { toolScroll.visibility = View.GONE; run() }
        tool("Catch me up") { catchUp() }
        tool("Translate") { quick("Translate", "Translate it into " + Store.str(this, "tr_lang", "English").ifBlank { "English" } + ".") }
        tool("Shorter") { quick("Shorter", "Make it shorter. Cut every spare word.") }
        tool("Funnier") { quick("Funnier", "Make it funnier, with a light touch.") }
        tool("Formal") { quick("Formal", "Make it polite and professional.") }
        tool("Softer") { quick("Softer", "Make it kinder and less blunt.") }
        tool("Snippets") { snippets() }
        if (!BuildConfig.PLAY_STORE) tool("Reader off") {
            val r = ChatReaderService.instance
            if (r == null) say("Chat reader is already off.") else { r.turnOff(); say("Chat reader off. Banking apps will stop warning. Turn it back on with your shortcut or in the Subtext app.", good) }
        }
        tool("Clipboard") { Store.setNum(this, "media_tab", 2); board = Board.EMOJI; buildKeys() }
        tool("GIFs") { Store.setNum(this, "media_tab", 1); board = Board.EMOJI; buildKeys() }
    }

    private fun actionButton(label: String, fill: Int?, onTap: () -> Unit): TextView {
        val b = TextView(this).apply {
            text = label
            textSize = 13f
            gravity = Gravity.CENTER
            maxLines = 1
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(13f), 0, dp(13f), 0)
            setTextColor(if (fill != null) ink else skin.text)
            background = if (fill != null) glow(fill, 17f) else pressable(skin.key, 17f)
            setOnClickListener { tick(it); onTap() }
        }
        actionRow.addView(b, LinearLayout.LayoutParams(-2, dp(34f)).apply { marginStart = dp(2.5f); marginEnd = dp(2.5f); gravity = Gravity.CENTER_VERTICAL })
        return b
    }

    private fun buildActions() {
        actionRow.removeAllViews()
        actionButton("✨ Reply", mode.color) { suggest(null) }
        actionButton(modeLabel(mode) + " ▾", null) {
            toolScroll.visibility = View.GONE
            chipScroll.visibility = if (chipScroll.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }.setTextColor(tint(mode.color))
        actionButton("Improve", null) { improve() }
        actionButton("Decode", null) { decode() }
        actionButton("💬 Starters", null) { starters(-1) }
        actionButton("Open in Claude", null) { openInClaude() }
        heatBtn = actionButton("🔥$heat", null) {
            heat = if (heat >= 5) 1 else heat + 1
            Store.setHeat(this, heat)
            heatBtn.text = "🔥$heat"
            say(when (heat) { 1 -> "Heat 1: safe and low-key."; 2 -> "Heat 2: relaxed."; 3 -> "Heat 3: confident."; 4 -> "Heat 4: bold."; else -> "Heat 5: maximum boldness." })
        }
        actionButton("⋯ More", null) {
            chipScroll.visibility = View.GONE
            toolScroll.visibility = if (toolScroll.visibility == View.VISIBLE) View.GONE else View.VISIBLE
        }
    }

    private fun say(s: String, color: Int = skin.dim) {
        status.setTextColor(if (color == skin.dim) color else tint(color))
        status.text = s
        status.visibility = if (s.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun idleStatus() {
        if (busy) return
        val p = Store.provider(this)
        when {
            secure -> say("")
            !Store.hasKey(this) -> say("Add your " + p.label + " API key in the Subtext app to get replies.", warn)
            Store.model(this).isEmpty() -> say("Pick a " + p.label + " model in the Subtext app.", warn)
            Store.manual(this) != null -> say("Shared chat loaded. Tap Reply.")
            // Reader off is a fair choice, so no nagging here. Reply says so when it needs the chat.
            cardRow.childCount == 0 -> say("")
        }
    }

    private fun stopPulse() {
        cardRow.animate().cancel()
        cardRow.alpha = 1f
    }

    private fun clearCards() {
        req++
        busy = false
        stopPulse()
        cardRow.removeAllViews()
        cardScroll.visibility = View.GONE
        findScroll.visibility = View.GONE
    }

    private fun cardBox(wide: Boolean, tappable: Boolean): LinearLayout {
        val screen = resources.displayMetrics.widthPixels
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = if (tappable) pressable(skin.card, 14f) else rounded(skin.card, 14f)
            setPadding(dp(13f), dp(9f), dp(13f), dp(10f))
            elevation = dp(2f).toFloat()
        }
        val w = if (wide) screen - dp(22f) else (screen * 0.74f).toInt()
        box.alpha = 0f
        box.translationY = dp(8f).toFloat()
        box.animate().alpha(1f).translationY(0f).setStartDelay(cardRow.childCount * 60L).setDuration(190).start()
        cardRow.addView(box, LinearLayout.LayoutParams(w, -2).apply { marginStart = dp(4f); marginEnd = dp(4f); topMargin = dp(2f); bottomMargin = dp(3f) })
        cardScroll.visibility = View.VISIBLE
        return box
    }

    private fun addCard(tag: String, body: String, color: Int, wide: Boolean, onTap: (() -> Unit)?, onHold: (() -> Unit)?) {
        val box = cardBox(wide, onTap != null)
        if (tag.isNotBlank()) box.addView(TextView(this).apply {
            text = tag.uppercase()
            textSize = 10f
            letterSpacing = 0.09f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(tint(color))
            setPadding(0, 0, 0, dp(2f))
        })
        box.addView(TextView(this).apply {
            text = body
            textSize = 14.5f
            setTextColor(skin.text)
            maxLines = if (wide) 9 else 5
            ellipsize = TextUtils.TruncateAt.END
            setLineSpacing(dp(2f).toFloat(), 1f)
        })
        if (onTap != null) box.setOnClickListener { tick(it); onTap() }
        if (onHold != null) box.setOnLongClickListener { it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onHold(); true }
    }

    /** A narrow card with one action, like "More" or "Close". */
    private fun addMini(label: String, onTap: () -> Unit) {
        val t = TextView(this).apply {
            text = label
            textSize = 13f
            gravity = Gravity.CENTER
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(skin.dim)
            background = pressable(skin.card, 14f)
            setOnClickListener { tick(it); onTap() }
        }
        cardRow.addView(t, LinearLayout.LayoutParams(dp(76f), -1).apply { marginStart = dp(4f); marginEnd = dp(4f); topMargin = dp(2f); bottomMargin = dp(3f) })
    }

    private fun skeleton() {
        cardRow.removeAllViews()
        val screen = resources.displayMetrics.widthPixels
        for (i in 0 until 2) {
            val box = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(skin.card, 14f)
                setPadding(dp(13f), dp(12f), dp(13f), dp(12f))
            }
            for (w in listOf(0.25f, 0.9f, 0.65f)) box.addView(View(this).apply { background = rounded(skin.keyAlt, 5f) },
                LinearLayout.LayoutParams((screen * 0.74f * w).toInt(), dp(if (w < 0.3f) 8f else 12f)).apply { bottomMargin = dp(8f) })
            cardRow.addView(box, LinearLayout.LayoutParams((screen * 0.74f).toInt(), -2).apply { marginStart = dp(4f); marginEnd = dp(4f) })
        }
        cardScroll.visibility = View.VISIBLE
        cardScroll.scrollTo(0, 0)
    }

    private fun pulse(id: Int) {
        if (id != req || !busy) { cardRow.alpha = 1f; return }
        cardRow.animate().alpha(if (cardRow.alpha > 0.7f) 0.4f else 1f).setDuration(520).withEndAction { pulse(id) }.start()
    }

    // ------------------------------------------------------------------ assistant logic

    private class Ctx(val pkg: String?, val parsed: Parsed, val memKey: String?, val memory: String, val voice: List<String>,
                      val provider: Provider, val key: String, val model: String, val about: String, val lines: Int, val chars: Int)

    private class Job(val label: String, val ask: String, val system: String, val user: String, val schema: JSONObject,
                      val max: Int, val render: (JSONObject, String) -> Unit)

    private fun opts(c: Ctx) = Prompts.Opts(mode, heat, c.pkg, Store.str(this, "custom_name"), Store.str(this, "custom_brief"),
        Store.num(this, "len", 0), Store.num(this, "emoji", 0), Store.str(this, "lang"))

    private fun userBlock(c: Ctx, draft: String?, withVoice: Boolean = true) =
        Prompts.userBlock(c.pkg, c.parsed, c.memory, if (withVoice) c.voice else emptyList(), draft, c.about, c.lines, c.chars)

    /**
     * Collects what a request needs. Runs on the main thread. Returns null after showing the reason.
     * `needSource` means the request is about the chat, so the reader or a shared chat must be available.
     */
    private fun gather(needSource: Boolean, needLines: Boolean): Ctx? {
        if (secure) return null
        val p = Store.provider(this)
        val key = Store.key(this)
        if (key.isEmpty()) { say("Add your " + p.label + " API key in the Subtext app first.", warn); return null }
        val model = Store.model(this)
        if (model.isEmpty()) { say("Pick a " + p.label + " model in the Subtext app first.", warn); return null }
        val pkg = currentInputEditorInfo?.packageName
        if (ChatParse.blocked(pkg)) { say("Subtext stays off in banking and password apps."); return null }

        val manual = Store.manual(this)
        var parsed: Parsed? = null
        if (manual != null) {
            parsed = ChatParse.fromText(manual)
        } else {
            val reader = ChatReaderService.instance
            if (reader == null) {
                if (needSource) { say(if (BuildConfig.PLAY_STORE) "Share a screenshot or chat text to Subtext first." else "Chat reader is off. Turn it on in the Subtext app, or share a screenshot to Subtext.", warn); return null }
            } else {
                parsed = try { reader.snapshot(pkg) } catch (e: Exception) { null }
                if (parsed != null && parsed.sided) Store.learn(this, parsed.lines.filter { it.who == Who.ME }.map { it.text })
            }
        }
        if (parsed == null) parsed = Parsed("", emptyList())
        if (needLines && parsed.lines.isEmpty()) { say("No messages found on this screen. Open a chat, or share a screenshot to Subtext.", warn); return null }

        val depth = Store.num(this, "depth", 1).coerceIn(0, 2)
        learnContact(parsed.title)
        val mk = if (Store.flag(this, "usemem")) Store.memKey(pkg, parsed.title) else null
        val voice = Store.voice(this).filter { it.length <= 90 }.takeLast(listOf(4, 8, 14)[depth])
        return Ctx(pkg, parsed, mk, Store.memory(this, mk), voice, p, key, model, Store.str(this, "about"),
            listOf(8, 14, 30)[depth], listOf(160, 280, 500)[depth])
    }

    /** Checks the cache, asks the user to confirm, then sends. */
    private fun launch(c: Ctx, job: Job, force: Boolean = false) {
        chipScroll.visibility = View.GONE
        toolScroll.visibility = View.GONE
        val k = c.provider.id + c.model + (job.system + "\u0000" + job.user).hashCode()
        if (!force && Store.flag(this, "cache")) cache[k]?.let {
            clearCards()
            Store.addSaved(this)
            try { job.render(it, "saved answer · free") } catch (e: Exception) { }
            return
        }
        val est = ((job.system.length + job.user.length + job.schema.toString().length) / 3.6f / 10).toInt() * 10 + 60
        val go = { send(c, job, k) }
        if (!Store.flag(this, "confirm")) { go(); return }

        clearCards()
        say("")
        val box = cardBox(true, false)
        box.addView(TextView(this).apply {
            text = job.ask
            textSize = 14.5f
            setTextColor(skin.text)
        })
        box.addView(TextView(this).apply {
            val pc = Store.price(this@SubtextIME, c.model)
            text = "About $est tokens" + (if (pc != null) " · about " + Pricing.money(Pricing.cost(pc, est, 300), Store.aed(this@SubtextIME)) else "") +
                " · " + c.provider.label + " · " + c.model
            textSize = 11.5f
            setTextColor(skin.dim)
            setPadding(0, dp(3f), 0, dp(9f))
        })
        val rowV = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun btn(label: String, fill: Boolean, tap: () -> Unit) = rowV.addView(TextView(this).apply {
            text = label
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(if (fill) ink else skin.text)
            background = if (fill) glow(mode.color, 10f) else pressable(skin.key, 10f)
            setOnClickListener { tick(it); tap() }
        }, LinearLayout.LayoutParams(0, dp(40f), if (fill) 1.6f else 1f).apply { marginEnd = dp(8f) })
        btn("Send", true) { go() }
        btn("Cancel", false) { clearCards(); idleStatus() }
        box.addView(rowV)
    }

    private fun send(c: Ctx, job: Job, cacheKey: String) {
        val id = ++req
        busy = true
        stopPulse()
        skeleton()
        say(job.label, mode.color)
        pulse(id)
        io.execute {
            var res: JSONObject? = null
            var err: String? = null
            var used = ""
            try {
                res = Llm.askJson(c.provider, c.key, c.model, job.system, job.user, job.schema, job.max)
                val usd = Store.addUsage(this, c.provider, c.model, Llm.lastIn, Llm.lastOut)
                used = (Llm.lastIn + Llm.lastOut).toString() + " tokens" + (if (usd >= 0) " · " + Pricing.money(usd, Store.aed(this)) else "")
            } catch (e: Exception) {
                err = when (e) {
                    is java.net.UnknownHostException, is java.net.SocketTimeoutException, is java.net.ConnectException -> "No connection to " + c.provider.label + ". Check your internet."
                    is org.json.JSONException -> "Unreadable answer: " + (e.message ?: "").take(90)
                    else -> e.message ?: "Something went wrong. Try again."
                }
            }
            main.post {
                if (id != req) return@post
                busy = false
                stopPulse()
                cardRow.removeAllViews()
                cardScroll.visibility = View.GONE
                if (res != null) {
                    cache[cacheKey] = res
                    try { job.render(res, used) } catch (e: Exception) { say("Display error: " + (e.message ?: e.javaClass.simpleName).take(90), bad) }
                } else say(err ?: "Something went wrong.", bad)
            }
        }
    }

    private fun chatAsk(c: Ctx, lead: String): String {
        val n = minOf(c.parsed.lines.size, c.lines)
        val who = if (c.parsed.title.isNotEmpty()) " with " + c.parsed.title else ""
        return "$lead the last $n messages$who to " + c.provider.label + "?"
    }

    private fun suggest(remixOf: String?, avoid: List<String> = emptyList()) {
        val c = gather(true, false) ?: return
        val m = mode
        val opener = c.parsed.lines.isEmpty()
        val job = Job(
            if (remixOf != null) "Writing more like it…" else if (opener) "Writing openers…" else "Reading the chat…",
            if (opener) "No messages on screen. Ask " + c.provider.label + " for opening lines?" else chatAsk(c, "Send"),
            Prompts.replySystem(opts(c), opener, avoid, remixOf), userBlock(c, null), Prompts.replySchema(), 700
        ) { o, cost ->
            val picked = Mode.of(o.optString("mode")).let { if (it == Mode.AUTO || m != Mode.AUTO) m else it }
            val color = picked.color
            val arr = o.optJSONArray("replies")
            val shown = ArrayList<String>()
            if (arr != null) for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                val text = r.optString("text").trim()
                if (text.isEmpty()) continue
                shown.add(text)
                addCard(r.optString("tag"), text, color, false, { insert(text, false) }, { suggest(text) })
            }
            if (shown.isEmpty()) { say("No replies came back. Try again.", bad); return@Job }
            addMini("↻\nMore") { suggest(null, avoid + shown) }
            addMini("✕\nClose") { clearCards(); idleStatus() }
            cardScroll.scrollTo(0, 0)
            val v = o.optJSONObject("vibe")
            val sb = StringBuilder()
            if (m == Mode.AUTO && picked != Mode.AUTO) sb.append(picked.label).append(" · ")
            if (v != null && !opener) {
                sb.append(v.optString("mood", "?")).append(" · interest ").append(v.optInt("interest", 50))
                v.optString("read").takeIf { it.isNotBlank() }?.let { sb.append(" · ").append(it) }
                sb.append(" · ")
            }
            say(sb.append(cost).toString(), color)
            o.optString("memory").takeIf { it.isNotBlank() }?.let { Store.setMemory(this, c.memKey, it) }
        }
        launch(c, job, force = avoid.isNotEmpty())
    }

    private fun decode() {
        val c = gather(true, true) ?: return
        launch(c, Job("Decoding their message…", chatAsk(c, "Send"), Prompts.decodeSystem(), userBlock(c, null, false), Prompts.decodeSchema(), 400) { o, cost ->
            val sb = StringBuilder(o.optString("meaning"))
            o.optString("watch").takeIf { it.isNotBlank() }?.let { sb.append("\n\nWatch out: ").append(it) }
            o.optString("move").takeIf { it.isNotBlank() }?.let { sb.append("\n\nBest move: ").append(it) }
            addCard("Decode · " + o.optString("tone"), sb.toString(), 0xFF60A5FA.toInt(), true, null, null)
            addMini("✕\nClose") { clearCards(); idleStatus() }
            say(cost)
        })
    }

    private fun catchUp() {
        val c = gather(true, true) ?: return
        launch(c, Job("Catching you up…", chatAsk(c, "Send"), Prompts.catchUpSystem(), userBlock(c, null, false), Prompts.catchUpSchema(), 400) { o, cost ->
            val sb = StringBuilder(o.optString("summary"))
            o.optString("asks").takeIf { it.isNotBlank() }?.let { sb.append("\n\nThey want: ").append(it) }
            o.optString("move").takeIf { it.isNotBlank() }?.let { sb.append("\n\nBest move: ").append(it) }
            addCard("Catch up", sb.toString(), 0xFF2DD4BF.toInt(), true, null, null)
            addMini("✕\nClose") { clearCards(); idleStatus() }
            say(cost)
        })
    }

    private fun draft(): String = currentInputConnection?.getExtractedText(ExtractedTextRequest(), 0)?.text?.toString()?.trim() ?: ""

    private fun improve() {
        val d = draft()
        if (d.isEmpty()) { say("Type your message first. Then tap Improve."); return }
        val c = gather(false, false) ?: return
        val m = mode
        val n = minOf(c.parsed.lines.size, c.lines)
        val ask = "Send your draft" + (if (n > 0) " and the last $n messages" else "") + " to " + c.provider.label + "?"
        launch(c, Job("Improving your text…", ask, Prompts.improveSystem(opts(c)), userBlock(c, d), Prompts.improveSchema(), 900) { o, cost ->
            val verdict = o.optString("verdict", "good").lowercase()
            val ok = verdict == "good"
            val color = if (ok) good else warn
            val arr = o.optJSONArray("rewrites")
            if (arr != null) for (i in 0 until arr.length()) {
                val r = arr.optJSONObject(i) ?: continue
                val text = r.optString("text").trim()
                if (text.isNotEmpty()) addCard(r.optString("tag"), text, if (i == 2) m.color else color, false, { insert(text, true) }, null)
            }
            addMini("✕\nClose") { clearCards(); idleStatus() }
            cardScroll.scrollTo(0, 0)
            say((if (ok) "Reads well. " else "Reads $verdict. ") + o.optString("why") + " · " + cost, color)
        })
    }

    /** One-shot edit of the typed text. Sends only the draft, so it costs few tokens. */
    private fun quick(name: String, instruction: String) {
        val d = draft()
        if (d.isEmpty()) { say("Type your message first. Then tap $name."); return }
        val c = gather(false, false) ?: return
        launch(c, Job("$name…", "Send your draft to " + c.provider.label + "?", Prompts.quickSystem(instruction), d.take(1500), Prompts.quickSchema(), 500) { o, cost ->
            val text = o.optString("text").trim()
            if (text.isEmpty()) { say("Nothing came back. Try again.", bad); return@Job }
            addCard("$name · tap to swap in", text, mode.color, true, { insert(text, true) }, null)
            addMini("✕\nClose") { clearCards(); idleStatus() }
            say(cost)
        })
    }

    private var packShown = 0

    /** Shows a starter pack. Free, no tokens. The first card asks the AI for starters based on the screen. */
    private fun starters(pack: Int) {
        clearCards()
        val i = if (pack < 0) Starters.forMode(mode, currentInputEditorInfo?.packageName) else pack % Starters.packs.size
        packShown = i
        val p = Starters.packs[i]
        val ai = cardBox(false, true)
        ai.background = glow(mode.color, 14f)
        ai.addView(TextView(this).apply {
            text = "✨ AI STARTERS"
            textSize = 10f
            letterSpacing = 0.09f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(ink)
        })
        ai.addView(TextView(this).apply {
            text = "Written for this chat or profile on screen"
            textSize = 14.5f
            setTextColor(ink)
        })
        ai.setOnClickListener { tick(it); aiStarters() }
        for (line in p.lines.shuffled().take(8)) addCard(p.name, line, mode.color, false, { insert(line, false) }, null)
        addMini("⇄\n" + Starters.packs[(i + 1) % Starters.packs.size].name) { starters(i + 1) }
        addMini("✕\nClose") { clearCards(); idleStatus() }
        cardScroll.scrollTo(0, 0)
        say(p.name + " pack · free, no tokens · [brackets] are yours to fill")
    }

    private fun aiStarters() {
        val c = gather(false, false) ?: return
        val pkg = c.pkg
        val max = listOf(700, 1200, 2200)[Store.num(this, "depth", 1).coerceIn(0, 2)]
        val screen = Store.manual(this)?.take(max)
            ?: (try { ChatReaderService.instance?.screenText(pkg, max) } catch (e: Exception) { null } ?: "")
        val ask = if (screen.isNotEmpty()) "Send the visible screen text (" + screen.length + " characters) to " + c.provider.label + " for starters?"
                  else "Nothing readable on screen. Ask " + c.provider.label + " for starters from your settings only?"
        launch(c, Job("Writing starters…", ask, Prompts.starterSystem(opts(c), screen.isNotEmpty()),
            Prompts.screenBlock(pkg, c.parsed.title, screen, c.memory, c.about), Prompts.starterSchema(), 600) { o, cost ->
            val arr = o.optJSONArray("starters")
            var n = 0
            if (arr != null) for (k in 0 until arr.length()) {
                val r = arr.optJSONObject(k) ?: continue
                val text = r.optString("text").trim()
                if (text.isEmpty()) continue
                n++
                addCard(r.optString("tag"), text, mode.color, false, { insert(text, false) }, { suggest(text) })
            }
            if (n == 0) { say("No starters came back. Try again.", bad); return@Job }
            addMini("⇄\nPacks") { starters(packShown) }
            addMini("✕\nClose") { clearCards(); idleStatus() }
            cardScroll.scrollTo(0, 0)
            say("Hold a starter for more like it · $cost", mode.color)
        })
    }

    /** Copies the last N messages and opens the Claude app with them. Uses no Subtext tokens. */
    /** Same as tapping the Subtext icon: brings the app back where you left it, or starts it. */
    private fun openApp() {
        val i = packageManager.getLaunchIntentForPackage(packageName) ?: Intent(this, MainActivity::class.java)
        try { startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); requestHideSelf(0) }
        catch (e: Exception) { say("Android blocked it. Open Subtext from your app list.", warn) }
    }

    private fun openInClaude() {
        if (secure) return
        val pkg = currentInputEditorInfo?.packageName
        if (ChatParse.blocked(pkg)) { say("Subtext stays off in banking and password apps."); return }
        val want = Store.num(this, "export_n", 50).coerceIn(10, 150)
        val appName = try { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg ?: "", 0)).toString() } catch (e: Exception) { "" }
        val intro = Store.str(this, "export_intro", DEFAULT_INTRO)
        val manual = Store.manual(this)
        if (manual != null) { deliver(ChatParse.export(ChatParse.fromText(manual), appName, intro), 0); return }
        val reader = ChatReaderService.instance
        if (reader == null) { say(if (BuildConfig.PLAY_STORE) "Share chat text to Subtext first." else "Chat reader is off. Turn it on in the Subtext app.", warn); return }

        clearCards()
        val id = req
        busy = true
        val box = cardBox(true, false)
        val label = TextView(this).apply { text = "Collecting messages…"; textSize = 14.5f; setTextColor(skin.text) }
        box.addView(label)
        box.addView(TextView(this).apply {
            text = "Subtext scrolls up through this chat, then puts it back."
            textSize = 12f; setTextColor(skin.dim); setPadding(0, dp(3f), 0, 0)
        })
        addMini("■\nStop") { clearCards(); idleStatus() }
        say("")
        io.execute {
            val got = try {
                reader.collect(pkg, want, { n -> main.post { if (id == req) label.text = "Collected $n of $want messages…" } }, { id != req })
            } catch (e: Exception) { null }
            main.post {
                if (id != req) return@post
                busy = false
                clearCards()
                if (got == null || got.lines.isEmpty()) { say("No messages found. Open a chat first.", warn); return@post }
                deliver(ChatParse.export(got, appName, intro), got.lines.size)
            }
        }
    }

    private fun deliver(text: String, count: Int) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = android.content.ClipData.newPlainText("Chat for Claude", text)
        // Marked sensitive: Android hides the preview and Subtext keeps it out of clipboard history.
        clip.description.extras = android.os.PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        try { cm.setPrimaryClip(clip) } catch (e: Exception) { }
        val n = if (count > 0) "$count messages" else "The chat"
        val ctx: Context = ChatReaderService.instance ?: this
        val claude = "com.anthropic.claude"
        val share = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
            .setPackage(claude).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val launch = packageManager.getLaunchIntentForPackage(claude)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val msg = try {
            if (Store.flag(this, "export_share")) { ctx.startActivity(share); "$n sent to Claude. Also copied." }
            else { ctx.startActivity(launch ?: throw android.content.ActivityNotFoundException()); "$n copied. Paste them in Claude." }
        } catch (e: Exception) {
            try {
                if (launch != null) { ctx.startActivity(launch); "$n copied. Paste them in Claude." }
                else { ctx.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://claude.ai/new")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); "Claude app not found. Opened claude.ai. $n copied, paste them there." }
            } catch (e2: Exception) { "$n copied. Open Claude and paste." }
        }
        say(msg, good)
    }

    private fun snippets() {
        val list = Store.snippets(this)
        clearCards()
        if (list.isEmpty()) { say("No snippets yet. Add them in the Subtext app, under Typing."); return }
        for (s in list.take(20)) addCard("", s, mode.color, false, { insert(s, false) }, null)
        addMini("✕\nClose") { clearCards(); idleStatus() }
        say("Tap a snippet to insert it. No tokens used.")
    }

    private fun paste() {
        val clip = try { (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip } catch (e: Exception) { null }
        val text = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).coerceToText(this)?.toString() ?: "" else ""
        if (text.isEmpty()) { say("The clipboard is empty. Hold 📋 for clipboard history."); return }
        insert(pad?.let { NumPad.fit(it, text) } ?: text, false)
    }

    private fun insert(text: String, replaceAll: Boolean) {
        val ic = currentInputConnection ?: return
        mark()
        if (replaceAll) ic.performContextMenuAction(android.R.id.selectAll)
        lastFix = null
        lastGlide = null
        pendingSpace = false
        ic.commitText(text, 1)
        Store.clearManual(this)
        updateCaps()
        showWords()
    }

    // ------------------------------------------------------------------ keys

    private fun tick(v: View) { v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP) }

    private fun ch(s: String, alts: String = "", letter: Boolean = false) =
        Key(s, s, 1f, Kind.CHAR, if (alts.isEmpty()) emptyList() else alts.split(" "), letter)

    private fun chars(list: List<String>) = list.map { ch(it) }

    /** Long-press extras per letter: numbers and symbols, then accents. */
    private val numAlts = mapOf(
        "q" to "1", "w" to "2", "e" to "3", "r" to "4", "t" to "5", "y" to "6", "u" to "7", "i" to "8", "o" to "9", "p" to "0",
        "a" to "@", "s" to "#", "d" to "$", "f" to "_", "g" to "&", "h" to "-", "j" to "+", "k" to "(", "l" to ")",
        "z" to "*", "x" to "\"", "c" to "'", "v" to ":", "b" to ";", "n" to "!", "m" to "?"
    )
    private val accentAlts = mapOf(
        "e" to "é è ê ë", "u" to "ú ü ù û", "i" to "í ï ì î", "o" to "ó ö ò ô", "a" to "á à â ä", "s" to "ß", "c" to "ç", "n" to "ñ"
    )

    /** 0: hold does nothing. 1: accents only. 2: numbers, symbols and accents. */
    private fun holdMode() = Store.num(this, "hold", 1).coerceIn(0, 2)

    private fun letters(s: String): List<Key> {
        val hold = holdMode()
        return s.map {
            val c = it.toString()
            val alts = when (hold) {
                0 -> ""
                1 -> accentAlts[c] ?: ""
                else -> listOfNotNull(numAlts[c], accentAlts[c]).joinToString(" ")
            }
            ch(c, alts, true)
        }
    }

    private fun bottom(switchLabel: String, target: String, emoji: Boolean = false): KeyRow = KeyRow(listOf(
        Key(switchLabel, target, 1.5f, Kind.SWITCH),
        ch(",", "' \" : ; -"),
        Key(if (emoji) "ABC" else "😊", if (emoji) "abc" else "emoji", 1f, Kind.SWITCH),
        Key("", " ", 4f, Kind.SPACE),
        ch(".", ", ? ! ' \" : ; - …"),
        if (emoji) Key("⌫", "", 1.5f, Kind.BACK) else Key("⏎", "", 1.5f, Kind.ENTER)
    ))

    private fun buildKeys() {
        keyBox.removeAllViews()
        keys = null
        val land = resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val h = dp((if (land) minOf(keyH(), 40) else keyH()).toFloat())
        val side = if (land) 0 else (resources.displayMetrics.widthPixels * 0.17f).toInt()
        val hand = Store.num(this, "onehand", 0)
        keyBox.setPadding(if (hand == 2) side else 0, 0, if (hand == 1) side else 0, 0)
        val padH = if (land) h else (h * 1.14f).toInt()
        val rows: List<KeyRow> = when (board) {
            Board.NUM -> {
                val type = pad ?: NumPad.Type.PLAIN
                val phone = type == NumPad.Type.PHONE
                NumPad.layout(type).map { r ->
                    KeyRow(r.map { s ->
                        when (s) {
                            NumPad.BACK -> Key(s, "", 1f, Kind.BACK)
                            NumPad.ENTER -> Key(s, "", 1f, Kind.ENTER)
                            NumPad.SPACE -> Key(s, " ")
                            else -> Key(s, s, 1f, Kind.CHAR, if (phone) NumPad.phoneHold[s] ?: emptyList() else emptyList(),
                                sub = if (phone && !land) NumPad.dialLetters[s] ?: "" else "")
                        }
                    })
                }
            }
            Board.LETTERS -> (if (Store.flag(this, "numrow", false)) listOf(KeyRow(chars("1234567890".map { it.toString() }))) else emptyList()) + listOf(
                KeyRow(letters("qwertyuiop")),
                KeyRow(letters("asdfghjkl"), 18f),
                KeyRow(listOf(Key("⇧", "", 1.5f, Kind.SHIFT)) + letters("zxcvbnm") + Key("⌫", "", 1.5f, Kind.BACK)),
                bottom("?123", "sym1")
            )
            Board.SYM1 -> listOf(
                KeyRow(chars("1234567890".map { it.toString() })),
                KeyRow(chars(listOf("@", "#", "$", "_", "&", "-", "+", "(", ")", "/"))),
                KeyRow(listOf(Key("=\\<", "sym2", 1.5f, Kind.SWITCH)) + chars(listOf("*", "\"", "'", ":", ";", "!", "?")) + Key("⌫", "", 1.5f, Kind.BACK)),
                bottom("ABC", "abc")
            )
            Board.SYM2 -> listOf(
                KeyRow(chars(listOf("~", "`", "|", "•", "√", "π", "÷", "×", "¶", "∆"))),
                KeyRow(chars(listOf("£", "¢", "€", "¥", "^", "°", "=", "{", "}", "\\"))),
                KeyRow(listOf(Key("?123", "sym1", 1.5f, Kind.SWITCH)) + chars(listOf("%", "©", "®", "™", "✓", "[", "]")) + Key("⌫", "", 1.5f, Kind.BACK)),
                bottom("ABC", "abc")
            )
            Board.EMOJI -> {
                keyBox.addView(MediaPanel(this, skin, mode.color, maxOf(h * 4, dp(264f)), mediaHost, pendingGifQuery.also { pendingGifQuery = null }).view, LinearLayout.LayoutParams(-1, -2))
                listOf(bottom("?123", "sym1", true))
            }
        }
        val v = KeysView(this, rows, if (board == Board.NUM) padH else h, keyListener, Store.haptic(this), Store.flag(this, "sound", false), Store.flag(this, "popups") && board != Board.NUM, skin, Store.flag(this, "hints", false), Store.flag(this, "capkeys", false),
            listOf(220L, 320L, 450L)[Store.num(this, "holdms", 1).coerceIn(0, 2)])
        v.pad = board == Board.NUM
        v.shift = shift
        v.accent = mode.color
        v.enterLabel = enterLabel()
        v.glide = glideOk()
        keys = v
        showWords()
        keyBox.addView(v, LinearLayout.LayoutParams(-1, -2))
    }

    private fun glideOk() = board == Board.LETTERS && wordsOn && Glide.ready && Store.flag(this, "glide")

    private fun styled(w: String): String = when {
        shift == 2 -> w.uppercase()
        else -> shown(w, shift == 1)
    }

    /** The letters right before the cursor. */
    private fun prefix(): String {
        val before = currentInputConnection?.getTextBeforeCursor(24, 0)?.toString() ?: return ""
        var i = before.length
        while (i > 0 && (before[i - 1].isLetter() || before[i - 1] == '\'')) i--
        if (i > 0 && !before[i - 1].isWhitespace() && before[i - 1] !in "([{\"-/") return ""
        return before.substring(i)
    }

    private fun completions(p: String): List<String> {
        val low = p.lowercase()
        val mine = userWords.entries.filter { it.value >= 2 && it.key.length > low.length && it.key.startsWith(low) }
            .sortedByDescending { it.value }.map { it.key }
        val before = currentInputConnection?.getTextBeforeCursor(40, 0)?.toString() ?: ""
        val prev = Fixer.prevTwo(before.dropLast(p.length))
        return (mine + Glide.complete(p, 3, prev)).distinct().take(3)
    }

    /** Fills the word strip: other readings of the last swipe, or completions of the word in progress. */
    private fun showWords() {
        for (t in wordSlots) t.setCompoundDrawablesRelative(null, null, null, null)
        shotShown = false
        val otp = otpFor()
        otpShown = otp
        val sh = if (otp == null) shotFor() else null
        showShotButton(sh != null)
        if (sh != null) {
            shotShown = true
            val mins = ((System.currentTimeMillis() - sh.at) / 60000).toInt()
            for (t in wordSlots) { val lp = t.layoutParams as LinearLayout.LayoutParams; if (lp.weight != 1f) { lp.weight = 1f; t.layoutParams = lp } }
            val labels = listOf(if (shotThumb == null) "🖼 Paste" else "Paste", if (mins < 1) "Screenshot, now" else "Screenshot, $mins min", "✕")
            for ((i, t) in wordSlots.withIndex()) {
                t.text = labels[i]
                t.typeface = if (i == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                t.setTextColor(if (i == 0) tint(mode.color) else skin.dim)
            }
            shotThumb?.let { bmp ->
                val d = android.graphics.drawable.BitmapDrawable(resources, bmp)
                val h = dp(32f)
                d.setBounds(0, 0, (h * bmp.width / maxOf(1, bmp.height)).coerceIn(dp(16f), dp(44f)), h)
                wordSlots[0].compoundDrawablePadding = dp(6f)
                wordSlots[0].setCompoundDrawablesRelative(d, null, null, null)
            }
            hasWords = true
            if (root != null) refreshStrip() // ✦ still flips to the AI actions
            return
        }
        val copied = clipFor()?.takeIf { it.text != otp?.code }
        clipShown = copied
        askShown = otp == null && copied == null && askFits()
        if (askShown) {
            val labels = listOf("Allow photos", "Screenshots off", "✕")
            for ((i, t) in wordSlots.withIndex()) {
                val lp = t.layoutParams as LinearLayout.LayoutParams
                lp.weight = listOf(1.25f, 1.35f, 0.35f)[i]; t.layoutParams = lp
                t.text = labels[i]
                t.typeface = if (i == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                t.setTextColor(if (i == 0) tint(mode.color) else skin.dim)
            }
            hasWords = true
            if (root != null) refreshStrip()
            return
        }
        // A copied number is often long, so it gets most of the row.
        val wide = otp == null && copied != null
        for ((i, t) in wordSlots.withIndex()) {
            val lp = t.layoutParams as LinearLayout.LayoutParams
            val w = if (wide) listOf(2.4f, 0.9f, 0.5f)[i] else if (copied != null) listOf(1.2f, 1.4f, 0.4f)[i] else 1f
            if (lp.weight != w) { lp.weight = w; t.layoutParams = lp }
        }
        if (otp != null || copied != null) {
            val clipText = copied?.let { if (it.hidden) "•".repeat(it.text.length.coerceAtMost(8)) else it.text }
            val labels = if (otp == null) listOf("Paste $clipText", "Copied", "✕")
                else listOf("🔑 " + otp.code, if (clipText != null) "Paste $clipText" else otp.from, "✕")
            for ((i, t) in wordSlots.withIndex()) {
                t.text = labels[i]
                t.typeface = if (i == 0) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                t.setTextColor(if (i == 0) tint(mode.color) else skin.dim)
            }
            hasWords = true
            forceActions = false
            if (root != null) refreshStrip()
            return
        }
        var list: List<String> = emptyList()
        var bold = -1
        pendFix = null
        if (wordsOn && board == Board.LETTERS) {
            val fx = lastFix
            val ss = sysSuggest
            if (fx != null) { list = listOf("“" + fx.first + "”", fx.second); bold = 1 }
            else if (ss != null) { list = listOf("→ " + ss.second); bold = 0 }
            else if (lastGlide != null) { list = glideAlts; bold = 0 }
            else if (Glide.ready) {
                val p = prefix()
                if (p.isNotEmpty()) {
                    val cap = p[0].isUpperCase()
                    list = completions(p).map { shown(it, cap) }
                    // What space is about to do, shown before it happens: your word on the left, the fix in bold.
                    val before = currentInputConnection?.getTextBeforeCursor(48, 0)?.toString() ?: ""
                    val head = before.dropLast(p.length)
                    val fix = if (fixOk && p.length >= 3 && before.endsWith(p) && (head.isEmpty() || head.last().isWhitespace())) planFix(p, head) else null
                    if (fix != null) {
                        pendFix = p to fix
                        list = listOf("“$p”", fix) + list.filter { !it.equals(fix, true) }.take(1)
                        bold = 1
                    }
                } else if (Pairs.ready && Store.flag(this, "predict")) {
                    // Next-word guesses once a sentence is under way. An empty box keeps the AI actions.
                    val before = currentInputConnection?.getTextBeforeCursor(40, 0)?.toString() ?: ""
                    if (before.endsWith(" ") && before.isNotBlank()) {
                        val pw = prevWord(before)
                        if (pw != null) list = Pairs.predict(pw, 3).map { shown(it, shift > 0) }
                    }
                }
            }
        }
        for ((i, t) in wordSlots.withIndex()) {
            t.text = list.getOrElse(i) { "" }
            t.typeface = if (i == bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            t.setTextColor(if (i == bold && !skin.light) mode.color else skin.text)
        }
        hasWords = list.isNotEmpty()
        if (root != null) refreshStrip()
    }

    /** Counts the word just finished, so words the user types often rise in the suggestions. */
    private fun learnWord() {
        val before = currentInputConnection?.getTextBeforeCursor(26, 0)?.toString() ?: return
        var i = before.length
        while (i > 0 && before[i - 1].isLetter()) i--
        val raw = before.substring(i)
        val w = raw.lowercase()
        if (w.length !in 2..20 || (i > 0 && !before[i - 1].isWhitespace())) return
        Glide.entry(w)?.let { e ->
            // Which language this user leans to, so the first word of a message is read the right way.
            if ((e.fe > 0f) != (e.fh > 0f) || Math.abs(e.fe - e.fh) > 1f) {
                langNow = (langNow ?: hindiPrior).let { it + 0.02f * ((if (e.fh > e.fe) 0.9f else 0.08f) - it) }
                langDirty = true
            }
        }
        // A word you capitalise mid-sentence twice, and no dictionary has, is a name. From then on it gets its capital by itself.
        if (raw.length >= 3 && raw[0].isUpperCase() && raw.drop(1).all { it.isLowerCase() } && !Glide.known(w) && !Proper.isName(w) &&
            before.substring(0, i).trimEnd().let { it.isNotEmpty() && it.last() !in ".!?\n:" }) {
            val n = (nameSeen[w] ?: 0) + 1
            nameSeen[w] = n
            if (n >= 2) learnNames(listOf(raw))
        }
        // Unknown words could be typos. They join your words only when you undo a correction or pick them.
        if (!Glide.known(w) && (userWords[w] ?: 0) < 3 && !(spellTrust && spellCache[w]?.first == true)) return
        // Words autocorrect would normally fix are not counted, or a few uncorrected typos would switch the fix off.
        if (AutoFix.fix(w) != null || AutoFix.proper.containsKey(w)) return
        val seen = userWords[w] ?: 0
        if (seen >= 90) return   // 100 and up is reserved for spellings you chose to keep
        userWords[w] = seen + 1
        wordsDirty = true
        prevWord(before.substring(0, i))?.let { if (Pairs.learn(it, w)) pairsDirty = true }
    }

    private var langNow: Float? = null
    private var langDirty = false
    private val nameSeen = HashMap<String, Int>()

    private fun learnNames(names: List<String>) {
        val old = Store.userNames(this)
        val new = names.filter { it.lowercase() !in old && !Proper.isName(it.lowercase()) }
        if (new.isEmpty()) return
        val m = LinkedHashMap(old)
        for (x in new) m[x.lowercase()] = x
        Store.setUserNames(this, m)
        Proper.setMine(m)
    }

    /** The person you are chatting with is a name too. Words with an everyday meaning, like "Mom" or "Office", are left out. */
    private fun learnContact(title: String) {
        val parts = title.trim().split(Regex("\\s+"))
        if (parts.size > 4) return
        learnNames(parts.filter { x -> x.length in 3..16 && x[0].isUpperCase() && x.drop(1).all { it in 'a'..'z' } && (!Glide.known(x.lowercase()) || Proper.contactName(x.lowercase())) })
    }

    /** A dictionary word the way it should be written here. */
    private fun shown(w: String, cap: Boolean): String = when {
        w == "i" || w.startsWith("i'") -> "I" + w.substring(1)
        namesOn && Proper.form(w) != null -> Proper.form(w)!!
        cap -> w.replaceFirstChar { it.uppercase() }
        else -> w
    }

    private fun pickWord(i: Int) {
        mark()
        Fixer.reset()
        val clip = clipShown
        val otp = otpShown
        if (otp != null || clip != null) {
            when {
                i == 2 -> {
                    otp?.let { Otp.markUsed(it.code) }
                    clip?.let { Store.setStr(this, "clip_done", it.id) }
                    padRow = false
                    applyBar(); showWords()
                }
                i == 0 && otp != null -> insertOtp(otp)
                clip != null -> insertClip(clip)
                otp != null -> insertOtp(otp)
            }
            return
        }
        if (askShown) {
            askPhotos = false; askShown = false
            if (i == 2) { Store.setFlag(this, "shots_quiet", true); showWords(); return }
            try {
                startActivity(Intent(this, MainActivity::class.java).putExtra("ask", "photos")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                requestHideSelf(0)
            } catch (e: Exception) { say("Open Subtext, tab Typing, card Recent screenshot.", warn); showWords() }
            return
        }
        if (shotShown) {
            shot?.let { if (i == 2) shotDone(it) else pasteShot(it) }
            return
        }
        val word = wordSlots[i].text.toString()
        if (word.isEmpty()) return
        val ic = currentInputConnection ?: return
        pendFix?.let { (typed, fix) ->
            if (i > 1) return@let
            if (prefix() != typed) { showWords(); return }
            if (i == 0) {
                // Keep my spelling: never change this word again.
                ic.commitText(" ", 1)
                keepWord(typed.lowercase())
            } else {
                ic.beginBatchEdit(); ic.deleteSurroundingText(typed.length, 0); ic.commitText("$fix ", 1); ic.endBatchEdit()
                lastFix = Triple(typed, fix, " ")
            }
            clearTaps()
            lastGlide = null; pendingSpace = false; sysSuggest = null
            updateCaps()
            showWords()
            return
        }
        sysSuggest?.let { (typed, fix) ->
            sysSuggest = null
            if (i == 0) {
                val before = ic.getTextBeforeCursor(typed.length + 1, 0)?.toString() ?: ""
                if (before.lowercase() == "$typed ") {
                    val out = if (before[0].isUpperCase()) fix.replaceFirstChar { it.uppercase() } else fix
                    ic.beginBatchEdit(); ic.deleteSurroundingText(typed.length + 1, 0); ic.commitText("$out ", 1); ic.endBatchEdit()
                }
                showWords()
                return
            }
        }
        if (lastFix != null) {
            if (i == 0) revertFix(true) else { lastFix = null; showWords() }
            return
        }
        val g = lastGlide
        lastFix = null
        ic.beginBatchEdit()
        if (g != null) {
            if (ic.getTextBeforeCursor(g.length, 0)?.toString() == g) ic.deleteSurroundingText(g.length, 0)
            ic.commitText(word, 1)
            lastGlide = word
            Fixer.reset()
            glideAlts = listOf(word) + glideAlts.filter { it != word }
        } else {
            val p = prefix()
            if (p.isNotEmpty()) ic.deleteSurroundingText(p.length, 0)
            ic.commitText(word, 1)
            lastGlide = null
        }
        ic.endBatchEdit()
        pendingSpace = true
        updateCaps()
        showWords()
    }

    private fun glided(xs: FloatArray, ys: FloatArray, count: Int) {
        val v = keys ?: return
        val ic = currentInputConnection ?: return
        val (cx, cy) = v.letterCenters()
        val head = ic.getTextBeforeCursor(90, 0)?.toString() ?: ""
        Glide.hindi = if (Store.flag(this, "hinglish")) Glide.hindiShare(head, hindiPrior) else 0f
        val found = Glide.decode(xs, ys, count, cx, cy, v.letterWidth, Fixer.prevTwo(head))
        if (found.isEmpty()) return
        val words = found.map { styled(it) }
        val before = ic.getTextBeforeCursor(1, 0)
        val gap = !before.isNullOrEmpty() && !before[0].isWhitespace() && before[0] !in "([{\"-/@#"
        lastFix = null
        ic.commitText((if (gap) " " else "") + words[0], 1)
        lastGlide = words[0]
        Fixer.reset()
        glideAlts = words
        pendingSpace = true
        updateCaps()
        showWords()
    }

    private var gifSearch: StringBuilder? = null
    private var gifQueryLabel: TextView? = null
    private var pendingGifQuery: String? = null

    /** Letter keys type into a GIF search instead of the app. */
    /** True while the search box looks for emoji. False means GIFs. */
    private var emojiFind = false

    private fun startSearch(forEmoji: Boolean) {
        gifSearch = StringBuilder()
        emojiFind = forEmoji
        board = Board.LETTERS
        shift = 0
        buildKeys()
        clearCards()
        val box = cardBox(true, false)
        box.addView(TextView(this).apply { text = if (forEmoji) "🔎 SEARCH EMOJI" else "🔎 SEARCH GIFS"; textSize = 10f; letterSpacing = 0.09f; typeface = Typeface.DEFAULT_BOLD; setTextColor(tint(mode.color)) })
        gifQueryLabel = TextView(this).apply { textSize = 16f; setTextColor(skin.text) }
        box.addView(gifQueryLabel)
        // Room for the close button beside the box.
        box.layoutParams = box.layoutParams.apply { width = resources.displayMetrics.widthPixels - dp(if (forEmoji) 106f else 190f) }
        if (!forEmoji) addMini("Search\n⏎") { runGifSearch() }
        addMini(if (forEmoji) "✕\nClose" else "✕\nCancel") { endSearch() }
        applyBar()
        if (forEmoji && !EmojiFind.ready) Thread {
            try {
                val paint = android.graphics.Paint()
                assets.open("emoji_words.txt").bufferedReader().useLines { EmojiFind.load(it) { e -> paint.hasGlyph(e) } }
            } catch (e: Exception) { }
            main.post { if (gifSearch != null && emojiFind) showGifQuery() }
        }.start()
        showGifQuery()
        say("")
    }

    /** Closes the search box and goes back to your message. */
    private fun endSearch() {
        gifSearch = null
        clearCards()
        idleStatus()
        board = if (numericField) Board.NUM else Board.LETTERS
        buildKeys()
        applyBar()
        updateCaps()
    }

    private fun showGifQuery() {
        val q = gifSearch?.toString() ?: ""
        gifQueryLabel?.text = q + "▌"
        if (gifSearch == null || !emojiFind) return
        val found = if (q.isBlank()) (Store.recentEmoji(this) + listOf("😂", "❤️", "🙏", "👍", "🎂", "🎉", "🔥", "😍", "😭", "🥳")).distinct().take(24) else EmojiFind.find(q)
        findRow.removeAllViews()
        findScroll.scrollTo(0, 0)
        findScroll.visibility = View.VISIBLE
        if (found.isEmpty()) {
            findRow.addView(TextView(this).apply {
                text = if (EmojiFind.ready) "No emoji for “${q.trim()}”. Try another word." else "Loading emoji…"
                textSize = 13f; setTextColor(skin.dim); gravity = Gravity.CENTER_VERTICAL; setPadding(dp(13f), 0, dp(13f), 0)
            }, LinearLayout.LayoutParams(-2, -1))
        }
        for (e in found) findRow.addView(TextView(this).apply {
            text = e
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(skin.text)
            background = pressable(Color.TRANSPARENT, 10f)
            // The search stays open, so you add several in a row.
            setOnClickListener { tick(it); mediaHost.commit(e); Store.addRecentEmoji(this@SubtextIME, e) }
        }, LinearLayout.LayoutParams(dp(48f), -1))
    }

    private fun runGifSearch() {
        val q = gifSearch?.toString()?.trim() ?: return
        gifSearch = null
        clearCards()
        idleStatus()
        pendingGifQuery = q.ifEmpty { null }
        Store.setNum(this, "media_tab", 1)
        board = Board.EMOJI
        buildKeys()
        applyBar()
    }

    private val mediaHost = object : MediaPanel.Host {
        override fun close() { board = if (numericField) Board.NUM else Board.LETTERS; buildKeys(); updateCaps() }
        override fun searchGifs() = startSearch(false)
        override fun searchEmoji() = startSearch(true)
        override fun commit(text: String) {
            lastFix = null; lastGlide = null; pendingSpace = false
            currentInputConnection?.commitText(text, 1)
        }
        override fun draft(): String = this@SubtextIME.draft()
        override fun note(s: String) { if (aiBox.visibility == View.VISIBLE) say(s) }
        override fun sendGif(file: java.io.File, pageUrl: String) {
            val ic = currentInputConnection ?: return
            val mimes = currentInputEditorInfo?.contentMimeTypes
            val ok = mimes != null && mimes.any { android.content.ClipDescription.compareMimeTypes("image/gif", it) }
            if (ok) {
                val uri = android.net.Uri.parse("content://app.subtext.gif/" + file.name)
                val info = android.view.inputmethod.InputContentInfo(uri, android.content.ClipDescription("GIF", arrayOf("image/gif")), android.net.Uri.parse(pageUrl))
                val sent = try { ic.commitContent(info, android.view.inputmethod.InputConnection.INPUT_CONTENT_GRANT_READ_URI_PERMISSION, null) } catch (e: Exception) { false }
                if (sent) { note(""); return }
            }
            ic.commitText(pageUrl, 1)
            note("This text box takes no GIFs. Link inserted.")
        }
    }

    /** Names the enter key after what the text box wants: Go, Search, Send, Next or Done. */
    private fun enterLabel(): String {
        if (gifSearch != null) return if (emojiFind) "Done" else "Search"
        val info = currentInputEditorInfo ?: return "⏎"
        if ((info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0) return "⏎"
        info.actionLabel?.toString()?.trim()?.takeIf { it.isNotEmpty() && it.length <= 7 }?.let { return it }
        return when (info.imeOptions and EditorInfo.IME_MASK_ACTION) {
            EditorInfo.IME_ACTION_GO -> "Go"
            EditorInfo.IME_ACTION_SEARCH -> "Search"
            EditorInfo.IME_ACTION_SEND -> "Send"
            EditorInfo.IME_ACTION_NEXT -> "Next"
            EditorInfo.IME_ACTION_DONE -> "Done"
            EditorInfo.IME_ACTION_PREVIOUS -> "Prev"
            else -> "⏎"
        }
    }

    private val keyListener = object : KeyListener {
        override fun onTap(x: Float, y: Float) { pendingTap = x to y }
        override fun onGlide(xs: FloatArray, ys: FloatArray, count: Int) {
            mark()
            clearTaps()
            val q = gifSearch
            if (q != null) {
                val v = keys ?: return
                val (cx, cy) = v.letterCenters()
                Glide.decode(xs, ys, count, cx, cy, v.letterWidth).firstOrNull()?.let { if (q.isNotEmpty() && q.last() != ' ') q.append(' '); q.append(it); showGifQuery() }
                return
            }
            glided(xs, ys, count)
        }
        override fun onChar(s: String) {
            mark()
            val out = if (shift > 0 && s.length == 1 && s[0].isLetter()) s.uppercase() else s
            gifSearch?.let { it.append(out.lowercase()); showGifQuery(); return }
            if (pendingSpace && s.isNotEmpty() && s[0].isLetterOrDigit()) currentInputConnection?.commitText(" ", 1)
            // Four dots in a row: run autocorrect over everything written so far.
            if (s == "." && fixOk && Store.flag(this@SubtextIME, "fixall") &&
                currentInputConnection?.getTextBeforeCursor(3, 0)?.toString() == "...") { fixAll(); return }
            val ender = s.length == 1 && s[0] in ".,!?;:"
            if (s.length == 1 && s[0].isLetter() || s.length == 1 && s[0].isDigit()) sysSuggest = null
            val fixed = if (ender) fixWord() else null
            val tap = pendingTap
            pendingTap = null
            type(out)
            if (s.length == 1 && s[0].isLetter()) {
                tapX.add(tap?.first ?: Float.NaN); tapY.add(tap?.second ?: Float.NaN)
                main.removeCallbacks(spellLater); main.postDelayed(spellLater, 140)
            } else clearTaps()
            if (fixed != null) { lastFix = Triple(fixed.first, fixed.second, out); showWords() }
        }
        override fun onBack(word: Boolean) {
            mark()
            val q = gifSearch
            if (q != null) { if (word) q.setLength(q.toString().trimEnd().lastIndexOf(' ') + 1) else if (q.isNotEmpty()) q.setLength(q.length - 1); showGifQuery(); return }
            delete(word)
        }
        override fun onShift() = tapShift()
        override fun onSwitch(target: String) {
            // The emoji key closes a search and brings the board back.
            if (target == "emoji" && gifSearch != null) { gifSearch = null; clearCards(); idleStatus(); board = Board.EMOJI; buildKeys(); applyBar(); return }
            board = if (numericField && target != "emoji" && gifSearch == null) Board.NUM else when (target) { "sym1" -> Board.SYM1; "sym2" -> Board.SYM2; "emoji" -> Board.EMOJI; else -> Board.LETTERS }
            buildKeys()
            updateCaps()
        }
        override fun onSpace() {
            mark()
            val q = gifSearch
            if (q != null) { q.append(' '); showGifQuery(); return }
            space()
            // After a symbol and a space you are back to words, so the letters return.
            if ((board == Board.SYM1 || board == Board.SYM2) && !numericField && Store.flag(this@SubtextIME, "symback")) {
                board = Board.LETTERS
                buildKeys()
                updateCaps()
            }
        }
        override fun onEnter() { mark(); if (gifSearch == null) enter() else if (emojiFind) endSearch() else runGifSearch() }
        override fun onCursor(dir: Int) {
            mark()
            clearTaps()
            sysSuggest = null
            lastFix = null
            lastGlide = null
            pendingSpace = false
            sendDownUpKeyEvents(if (dir > 0) android.view.KeyEvent.KEYCODE_DPAD_RIGHT else android.view.KeyEvent.KEYCODE_DPAD_LEFT)
        }
        override fun onPicker() {
            (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).showInputMethodPicker()
        }
    }

    private fun tapShift() {
        val now = System.currentTimeMillis()
        shift = when {
            shift == 2 -> 0
            now - lastShiftAt < 350 -> 2
            shift == 1 -> 0
            else -> 1
        }
        lastShiftAt = now
        keys?.shift = shift
    }

    private fun updateCaps() {
        if (shift == 2 || board != Board.LETTERS) return
        val info = currentInputEditorInfo
        val ic = currentInputConnection
        val on = info != null && ic != null && info.inputType != InputType.TYPE_NULL && ic.getCursorCapsMode(info.inputType) != 0
        shift = if (on) 1 else 0
        keys?.shift = shift
    }

    /**
     * Decides what a finished word should become, without touching the text. Used for the live preview in the strip
     * and again when space is pressed, so what you see is what you get. `head` is the text before the word.
     */
    private fun planFix(word: String, head: String, useTaps: Boolean = true): String? {
        val p = Fixer.plan(word, head, fixEnv(), if (useTaps) tapsFor(word) else null)
        lastWhy = p.why
        return p.fix
    }

    private fun fixEnv() = Fixer.Env(
        count = { userWords[it] ?: 0 },
        sysValid = { spellTrust && spellCache[it]?.first == true },
        sysFix = { if (spellTrust) spellCache[it]?.second else null },
        hinglish = Store.flag(this, "hinglish"),
        hindi = hindiPrior,
        names = namesOn
    )

    private val namesOn get() = Store.flag(this, "names")

    /** Where this user sits between English and Hindi. Moves a little with every finished word. */
    private val hindiPrior: Float get() = langNow ?: (Store.str(this, "hindi_prior").toFloatOrNull() ?: 0.35f).also { langNow = it }

    private fun wholeText(): String? =
        currentInputConnection?.getExtractedText(ExtractedTextRequest(), 0)?.takeIf { it.startOffset == 0 }?.text?.toString()

    /** Runs when four dots are typed: removes the dots and corrects the whole message, with one tap to undo. */
    private fun fixAll() {
        val ic = currentInputConnection ?: return
        val x = ic.getExtractedText(ExtractedTextRequest(), 0)
        val full = x?.text?.toString()
        val cur = x?.selectionStart ?: -1
        if (x == null || full == null || x.startOffset != 0 || full.length > 6000 || cur < 3 || cur > full.length || full.substring(cur - 3, cur) != "...") {
            ic.commitText(".", 1)   // the box does not share its text: just type the dot
            return
        }
        if (!Glide.ready) {
            ic.commitText(".", 1)
            say(dictError?.let { "The dictionary failed to load: $it" } ?: "The dictionary is still loading. Delete one dot and type it again in a moment.", warn)
            return
        }
        mark()
        clearTaps()
        lastFix = null; lastGlide = null; pendingSpace = false; sysSuggest = null
        // Take the dots out first, then correct what is left.
        ic.beginBatchEdit()
        ic.setSelection(cur, cur)
        ic.deleteSurroundingText(3, 0)
        ic.endBatchEdit()
        applyFixes(full.removeRange(cur - 3, cur))
    }

    /** Corrects `body`, which must be the whole text of the box, and shows what changed. */
    private fun applyFixes(body: String) {
        val ic = currentInputConnection ?: return
        val r = Fixer.text(body, fixEnv())
        clearCards()
        if (r.changes.isNotEmpty()) {
            mark()
            ic.beginBatchEdit()
            ic.setSelection(0, body.length)
            ic.commitText(r.text, 1)
            ic.endBatchEdit()
            addCard("Fixed " + r.changes.size + (if (r.changes.size == 1) " word" else " words") + " · tap to undo", r.changes.joinToString(", "), good, r.kept.isEmpty(), {
                if (wholeText() == r.text) {
                    mark()
                    currentInputConnection?.let { c -> c.beginBatchEdit(); c.setSelection(0, r.text.length); c.commitText(body, 1); c.endBatchEdit() }
                    clearCards(); say("Undone.")
                } else { clearCards(); say("The text changed since, so there is nothing to undo.") }
            }, null)
        }
        if (r.kept.isNotEmpty()) {
            // Words the user once chose to keep. Say so, and offer to correct them after all.
            addCard("On your keep list · tap to fix these too", r.kept.joinToString(", "), warn, r.changes.isEmpty(), {
                for (w in r.kept) userWords.remove(w.lowercase())
                Store.setUserWords(this, userWords)
                wordsDirty = false
                wholeText()?.let { applyFixes(it) }
            }, null)
        }
        if (r.changes.isEmpty() && r.kept.isEmpty()) {
            say("Checked " + r.checked + (if (r.checked == 1) " word" else " words") + ". No typos found.", good)
        } else {
            addMini("✨\nAI fix") { quick("Fix", "Fix spelling, grammar and punctuation only. Change nothing else.") }
            addMini("✕\nClose") { clearCards(); idleStatus() }
            cardScroll.scrollTo(0, 0)
            say("")
        }
        updateCaps()
        showWords()
    }

    /** Fixes the word before the cursor. Returns (original, replacement), or null. */
    private fun fixWord(): Pair<String, String>? {
        if (!fixOk) return null
        val ic = currentInputConnection ?: return null
        val before = ic.getTextBeforeCursor(48, 0)?.toString() ?: return null
        var i = before.length
        while (i > 0 && (before[i - 1].isLetter() || before[i - 1] == '\'')) i--
        val word = before.substring(i)
        if (i > 0 && !before[i - 1].isWhitespace()) return null
        val rep = planFix(word, before.substring(0, i))
        if (word.isNotEmpty()) Diag.last = if (rep != null) "“$word” changed to “$rep”" else "“$word” left as typed: $lastWhy"
        if (rep == null) return null
        ic.beginBatchEdit()
        ic.deleteSurroundingText(word.length, 0)
        ic.commitText(rep, 1)
        ic.endBatchEdit()
        return word to rep
    }

    private fun type(s: String) {
        val ic = currentInputConnection ?: return
        lastFix = null
        lastGlide = null
        pendingSpace = false
        forceActions = false
        ic.commitText(s, 1)
        updateCaps()
        showWords()
    }

    /** Fixes the word before the last one when the new word shows what was meant: "required go be" to "required to be". */
    private fun retroFix() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(120, 0)?.toString() ?: return
        if (!before.endsWith(" ")) return
        val (old, new) = Fixer.back(before.dropLast(1), fixEnv()) ?: return
        ic.beginBatchEdit()
        ic.deleteSurroundingText(old.length + 1, 0)
        ic.commitText("$new ", 1)
        ic.endBatchEdit()
        lastFix = Triple(old, new, " ")
    }

    /** Puts capitals on a name of several words once its last word is typed: "burj khalifa", "asha sharma". */
    private fun capPhrase(ic: InputConnection): Pair<String, String>? {
        val before = ic.getTextBeforeCursor(90, 0)?.toString() ?: return null
        val tail = Regex("[A-Za-z']+(?: [A-Za-z']+){1,4}$").find(before) ?: return null
        if (tail.range.first > 0 && !before[tail.range.first - 1].isWhitespace()) return null
        val cased = Proper.apply(tail.value) { (userWords[it] ?: 0) >= Fixer.KEEP || undone.containsKey(it) }
        if (cased == tail.value || cased.length != tail.value.length) return null
        var i = tail.value.indices.first { cased[it] != tail.value[it] }
        while (i > 0 && tail.value[i - 1] != ' ') i--
        val old = tail.value.substring(i); val new = cased.substring(i)
        ic.beginBatchEdit()
        ic.deleteSurroundingText(old.length, 0)
        ic.commitText(new, 1)
        ic.endBatchEdit()
        return old to new
    }

    private fun space() {
        val ic = currentInputConnection ?: return
        val now = System.currentTimeMillis()
        val before = ic.getTextBeforeCursor(2, 0)
        if (now - lastSpaceAt < 400 && before != null && before.length == 2 && before[1] == ' ' && Character.isLetterOrDigit(before[0])) {
            lastFix = null
            ic.deleteSurroundingText(1, 0)
            ic.commitText(". ", 1)
            lastSpaceAt = 0
        } else {
            val finished = prefix()
            sysSuggest = null
            var fixed = fixWord()
            if (fixOk && namesOn && finished.isNotEmpty()) {
                val typed = fixed?.first
                capPhrase(ic)?.let { (old, new) ->
                    // The undo must bring back what was typed, before any correction of the last word.
                    fixed = (if (typed != null && old.endsWith(fixed!!.second)) old.removeSuffix(fixed!!.second) + typed else old) to new
                }
            }
            clearTaps()
            if (fixed == null && finished.length >= 3) spellAsk(finished)
            if (fixed == null && wordsOn && lastGlide == null) learnWord()
            lastFix = null
            ic.commitText(" ", 1)
            fixed?.let { lastFix = Triple(it.first, it.second, " ") }
            lastSpaceAt = now
        }
        if (lastFix == null && fixOk) retroFix()
        lastGlide = null
        pendingSpace = false
        updateCaps()
        showWords()
    }

    /**
     * Undoes the last autocorrect. Tapping your quoted word in the strip is a clear choice, so that spelling is kept from then on.
     * A backspace is often only a slip or a retry, so it takes three of them before a word is kept.
     */
    private fun revertFix(chosen: Boolean): Boolean {
        val ic = currentInputConnection ?: return false
        val fix = lastFix ?: return false
        lastFix = null
        val tail = fix.second + fix.third
        if (ic.getTextBeforeCursor(tail.length, 0)?.toString() != tail) { showWords(); return false }
        ic.beginBatchEdit()
        ic.deleteSurroundingText(tail.length, 0)
        ic.commitText(fix.first + fix.third, 1)
        ic.endBatchEdit()
        val k = fix.first.lowercase()
        Fixer.reset()
        if (!k.contains(' ')) {
            val n = (undone[k] ?: 0) + 1
            undone[k] = n
            if (chosen || n >= 3) keepWord(k)
        }
        updateCaps()
        showWords()
        return true
    }

    private fun keepWord(k: String) {
        userWords[k] = Fixer.KEEP
        undone.remove(k)
        Store.setUserWords(this, userWords)
        wordsDirty = false
        if (aiBox.visibility == View.VISIBLE && cardRow.childCount == 0)
            say("“$k” is now on your keep list. Remove it in the Subtext app, under Typing.")
    }

    private fun delete(word: Boolean) {
        val ic = currentInputConnection ?: return
        val fix = lastFix
        lastFix = null
        pendingSpace = false
        // Backspace right after a swiped word removes the whole word.
        val g = lastGlide
        lastGlide = null
        if (g != null && ic.getTextBeforeCursor(g.length, 0)?.toString() == g) {
            ic.deleteSurroundingText(g.length, 0)
            updateCaps()
            showWords()
            return
        }
        // Backspace right after an autocorrect puts the original word back.
        if (fix != null) { lastFix = fix; if (revertFix(false)) return }
        sysSuggest = null
        val sel = ic.getSelectedText(0)
        if (!sel.isNullOrEmpty()) { ic.commitText("", 1); clearTaps() }
        else if (word) {
            clearTaps()
            val before = ic.getTextBeforeCursor(60, 0)?.toString() ?: ""
            var i = before.length
            while (i > 0 && before[i - 1].isWhitespace()) i--
            while (i > 0 && !before[i - 1].isWhitespace()) i--
            ic.deleteSurroundingText(maxOf(1, before.length - i), 0)
        } else {
            // Remove a whole code point so emoji do not break in half.
            val before = ic.getTextBeforeCursor(2, 0)
            val n = if (before != null && before.length == 2 && Character.isSurrogatePair(before[0], before[1])) 2 else 1
            ic.deleteSurroundingText(n, 0)
            if (tapX.isNotEmpty()) { tapX.removeAt(tapX.size - 1); tapY.removeAt(tapY.size - 1) }
        }
        updateCaps()
        showWords()
    }

    private fun enter() {
        if (currentInputConnection == null) return
        lastFix = null
        lastGlide = null
        pendingSpace = false
        // Runs the text box's own action (Go, Search, Send). With no action it sends a real Enter key,
        // which submits web forms and adds a new line in message boxes.
        sendKeyChar('\n')
        updateCaps()
        showWords()
    }
}
