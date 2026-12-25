package app.subtext

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.FrameLayout
import android.widget.GridView
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.util.concurrent.Executors

/** The emoji, GIF and clipboard board shown in place of the letter keys. */
class MediaPanel(private val ctx: Context, private val skin: Skin, private val accent: Int, private val height: Int, private val host: Host, private val startQuery: String? = null) {
    interface Host {
        fun commit(text: String)
        fun sendGif(file: File, pageUrl: String)
        fun draft(): String
        fun note(s: String)
        /** Back to the letter keys. */
        fun close()
        /** Type a GIF search with the keyboard. */
        fun searchGifs()
        /** Type an emoji search with the keyboard. */
        fun searchEmoji()
    }

    companion object {
        private var emoji: List<Pair<String, List<String>>>? = null
        private val pool = Executors.newFixedThreadPool(4)
        /** Full-height board. Survives rebuilds, resets after a pick. */
        var expanded = false
    }

    private val main = Handler(Looper.getMainLooper())
    private var alive = true
    private var gifReq = 0
    val view = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val tabs = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    /** The panel body. A sideways swipe moves to the next emoji group or tab. Up and down still scroll. */
    private inner class SwipeFrame(c: Context) : FrameLayout(c) {
        /** Top strip where sideways swipes belong to the content, e.g. the row of GIF search chips. */
        var guardTop = 0
        private var x0 = 0f
        private var y0 = 0f
        private var mine = false
        private val slop = android.view.ViewConfiguration.get(c).scaledTouchSlop

        override fun onInterceptTouchEvent(e: android.view.MotionEvent): Boolean {
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> { x0 = e.x; y0 = e.y; mine = false }
                android.view.MotionEvent.ACTION_MOVE -> if (!mine && y0 > guardTop) {
                    val dx = e.x - x0
                    val dy = e.y - y0
                    if (Math.abs(dx) > slop * 2 && Math.abs(dx) > Math.abs(dy) * 1.8f) mine = true
                }
            }
            return mine
        }

        @android.annotation.SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(e: android.view.MotionEvent): Boolean {
            if (!mine) return super.onTouchEvent(e)
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_UP -> { mine = false; if (Math.abs(e.x - x0) > dp(44f)) swipe(if (e.x < x0) 1 else -1) }
                android.view.MotionEvent.ACTION_CANCEL -> mine = false
            }
            return true
        }
    }

    private val body = SwipeFrame(ctx)
    private var emojiCat = -1
    private var pickEmoji: ((Int) -> Unit)? = null

    /** dir 1: next, as when swiping left. Emoji groups come first, then the GIF and Clipboard tabs. */
    private fun swipe(dir: Int) {
        val pick = pickEmoji
        if (tab == 0 && pick != null && emojiCat + dir in 0..9) pick(emojiCat + dir)
        else if (tab + dir in 0..2) show(tab + dir)
        else return
        body.translationX = dir * dp(36f).toFloat()
        body.alpha = 0.4f
        body.animate().translationX(0f).alpha(1f).setDuration(140).start()
    }
    private var tab = 0
    private fun bodyH() = if (expanded) maxOf(height, (ctx.resources.displayMetrics.heightPixels * 0.6f).toInt()) else height

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ctx.resources.displayMetrics).toInt()
    private fun round(color: Int, r: Float) = GradientDrawable().apply { setColor(color); cornerRadius = dp(r).toFloat() }
    private fun tint(c: Int) = if (skin.light) skin.text else c

    init {
        view.addView(tabs, LinearLayout.LayoutParams(-1, dp(38f)))
        view.addView(body, LinearLayout.LayoutParams(-1, bodyH()))
        view.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) { alive = false }
        })
        show(if (startQuery != null) 1 else Store.num(ctx, "media_tab", 0))
    }

    private fun setExpanded(on: Boolean) {
        expanded = on
        body.layoutParams = (body.layoutParams as LinearLayout.LayoutParams).apply { height = bodyH() }
        body.requestLayout()
        drawTabs()
    }

    private fun label(text: String, size: Float, color: Int) = TextView(ctx).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        gravity = Gravity.CENTER
    }

    private fun show(t: Int) {
        tab = t
        Store.setNum(ctx, "media_tab", tab)
        gifReq++
        drawTabs()
        body.removeAllViews()
        pickEmoji = null
        body.guardTop = if (tab == 1) dp(38f) else 0
        when (tab) { 0 -> emojiTab(); 1 -> gifTab(); else -> clipTab() }
    }

    private fun drawTabs() {
        tabs.removeAllViews()
        for ((i, name) in listOf("Emoji", "GIF", "Clipboard").withIndex()) {
            val t = label(name, 13.5f, if (i == tab) 0xFF101216.toInt() else skin.text)
            t.typeface = if (i == tab) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            t.background = round(if (i == tab) accent else skin.keyAlt, 10f)
            t.setOnClickListener { show(i) }
            tabs.addView(t, LinearLayout.LayoutParams(0, -1, 1f).apply { marginStart = dp(3f); marginEnd = dp(3f); topMargin = dp(2f); bottomMargin = dp(4f) })
        }
        val grow = label(if (expanded) "⌄" else "⤢", 17f, skin.text)
        grow.background = round(skin.keyAlt, 10f)
        grow.setOnClickListener { setExpanded(!expanded) }
        tabs.addView(grow, LinearLayout.LayoutParams(dp(46f), -1).apply { marginStart = dp(3f); marginEnd = dp(3f); topMargin = dp(2f); bottomMargin = dp(4f) })
    }

    // ------------------------------------------------------------------ emoji

    private fun emojiTab() {
        val data = emoji
        if (data == null) {
            body.addView(label("Loading emoji…", 13f, skin.dim))
            pool.execute {
                val paint = Paint()
                val loaded = try {
                    ctx.assets.open("emoji.txt").bufferedReader().readLines().mapNotNull { line ->
                        val tab = line.indexOf('\t')
                        if (tab <= 0) null else line.substring(0, tab) to line.substring(tab + 1).split(' ').filter { it.isNotEmpty() && paint.hasGlyph(it) }
                    }
                } catch (e: Exception) { emptyList() }
                emoji = loaded
                main.post { if (alive && Store.num(ctx, "media_tab", 0) == 0) { body.removeAllViews(); emojiTab() } }
            }
            return
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val cats = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val grid = GridView(ctx).apply {
            numColumns = GridView.AUTO_FIT
            columnWidth = dp(44f)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            isVerticalScrollBarEnabled = false
            selector = round(skin.down, 8f)
        }
        val icons = listOf("🕘", "😀", "👋", "🐻", "🍔", "⚽", "🚗", "💡", "🔣", "🚩")
        fun pick(i: Int) {
            emojiCat = i
            val list = if (i == 0) Store.recentEmoji(ctx) else data.getOrNull(i - 1)?.second ?: emptyList()
            for (k in 0 until cats.childCount) cats.getChildAt(k).background = round(if (k == i) skin.key else Color.TRANSPARENT, 8f)
            grid.adapter = object : BaseAdapter() {
                override fun getCount() = list.size
                override fun getItem(p: Int) = list[p]
                override fun getItemId(p: Int) = p.toLong()
                override fun getView(p: Int, old: View?, parent: ViewGroup?): View {
                    val t = (old as? TextView) ?: label("", 25f, skin.text).apply { layoutParams = ViewGroup.LayoutParams(-1, dp(44f)) }
                    t.text = list[p]
                    return t
                }
            }
            grid.setOnItemClickListener { _, _, p, _ ->
                host.commit(list[p])
                if (i != 0) Store.addRecentEmoji(ctx, list[p])
            }
        }
        for ((i, ic) in icons.withIndex()) {
            val t = label(ic, 18f, skin.text)
            t.setOnClickListener { pick(i) }
            cats.addView(t, LinearLayout.LayoutParams(0, -1, 1f))
        }
        val find = label("🔎  Search emoji: birthday, boat, dil", 13.5f, skin.dim).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14f), 0, dp(14f), 0)
            background = round(skin.keyAlt, 16f)
            contentDescription = "Search emoji"
            setOnClickListener { host.searchEmoji() }
        }
        col.addView(find, LinearLayout.LayoutParams(-1, dp(32f)).apply { marginStart = dp(3f); marginEnd = dp(3f); bottomMargin = dp(2f) })
        col.addView(cats, LinearLayout.LayoutParams(-1, dp(36f)))
        col.addView(grid, LinearLayout.LayoutParams(-1, 0, 1f))
        body.addView(col)
        pickEmoji = { pick(it) }
        pick(if (emojiCat >= 0) emojiCat else if (Store.recentEmoji(ctx).isEmpty()) 1 else 0)
    }

    // ------------------------------------------------------------------ GIFs (GIPHY)

    private fun get(url: String): ByteArray {
        val con = URL(url).openConnection() as HttpURLConnection
        try {
            con.connectTimeout = 12000
            con.readTimeout = 20000
            if (con.responseCode !in 200..299) throw java.io.IOException("GIPHY error " + con.responseCode + ". Check the GIPHY key in the Subtext app.")
            return con.inputStream.use { it.readBytes() }
        } finally { con.disconnect() }
    }

    private fun decode(bytes: ByteArray): Drawable? = try {
        if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeDrawable(ImageDecoder.createSource(ByteBuffer.wrap(bytes)))
        else android.graphics.drawable.BitmapDrawable(ctx.resources, BitmapFactory.decodeByteArray(bytes, 0, bytes.size))
    } catch (e: Exception) { null }

    private fun gifTab() {
        val key = Store.secretOf(ctx, "giphy")
        if (key.isEmpty()) {
            body.addView(label("Add a free GIPHY API key in the Subtext app (AI tab) to search GIFs.", 13.5f, skin.dim).apply { setPadding(dp(24f), 0, dp(24f), 0) })
            return
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val chips = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val left = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val right = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val cols = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dp(4f), 0, dp(4f), dp(4f)) }
        cols.addView(left, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = dp(3f) })
        cols.addView(right, LinearLayout.LayoutParams(0, -2, 1f).apply { marginStart = dp(3f) })
        val scroll = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(cols) }
        val cellW = (ctx.resources.displayMetrics.widthPixels - dp(26f)) / 2

        var query: String? = null
        var offset = 0
        var loading = false
        var done = false
        var leftH = 0
        var rightH = 0

        fun message(s: String) {
            left.removeAllViews(); right.removeAllViews()
            left.addView(label(s, 13f, skin.dim).apply { setPadding(dp(8f), dp(24f), dp(8f), 0) })
        }

        fun page(reset: Boolean, q: String?) {
            if (reset) {
                gifReq++
                query = q; offset = 0; done = false; leftH = 0; rightH = 0
                scroll.scrollTo(0, 0)
                message(if (q == null) "Loading trending GIFs…" else "Searching “$q”…")
            }
            val id = gifReq
            loading = true
            val start = offset
            pool.execute {
                try {
                    val base = "https://api.giphy.com/v1/gifs/"
                    val url = (if (q == null) base + "trending?" else base + "search?q=" + URLEncoder.encode(q, "UTF-8") + "&") +
                        "api_key=$key&limit=24&offset=$start&rating=pg-13"
                    val res = JSONObject(String(get(url), Charsets.UTF_8))
                    val arr = res.optJSONArray("data")
                    val total = res.optJSONObject("pagination")?.optInt("total_count", 0) ?: 0
                    main.post {
                        if (!alive || id != gifReq) return@post
                        loading = false
                        if (start == 0) { left.removeAllViews(); right.removeAllViews() }
                        if (arr == null || arr.length() == 0) { done = true; if (start == 0) message("No GIFs found."); return@post }
                        for (i in 0 until arr.length()) {
                            val g = arr.optJSONObject(i) ?: continue
                            val imgs = g.optJSONObject("images") ?: continue
                            val thumb = imgs.optJSONObject("fixed_width_downsampled") ?: imgs.optJSONObject("fixed_width") ?: continue
                            val full = (imgs.optJSONObject("downsized") ?: imgs.optJSONObject("fixed_width") ?: thumb).optString("url")
                            val w = thumb.optString("width").toIntOrNull() ?: 200
                            val h = thumb.optString("height").toIntOrNull() ?: 200
                            val th = (cellW * h / maxOf(1, w)).coerceIn(dp(60f), dp(320f))
                            val iv = ImageView(ctx).apply {
                                scaleType = ImageView.ScaleType.CENTER_CROP
                                background = round(skin.keyAlt, 10f)
                                clipToOutline = true
                            }
                            val target = if (leftH <= rightH) left else right
                            if (target === left) leftH += th else rightH += th
                            target.addView(iv, LinearLayout.LayoutParams(-1, th).apply { bottomMargin = dp(6f) })
                            val gid = g.optString("id").filter { it.isLetterOrDigit() }
                            iv.setOnClickListener { pickGif(gid, full, g.optString("url")) }
                            pool.execute {
                                val d = try { decode(get(thumb.optString("url"))) } catch (e: Exception) { null }
                                main.post { if (alive && id == gifReq && d != null) { iv.setImageDrawable(d); if (Build.VERSION.SDK_INT >= 28) (d as? AnimatedImageDrawable)?.start() } }
                            }
                        }
                        offset = start + arr.length()
                        if ((total in 1..offset) || offset >= 240) done = true
                    }
                } catch (e: Exception) {
                    main.post { if (alive && id == gifReq) { loading = false; if (start == 0) message(e.message ?: "GIF search failed. Check your internet.") } }
                }
            }
        }

        // Endless scroll: the next page loads before you reach the bottom.
        scroll.setOnScrollChangeListener { v, _, y, _, _ ->
            if (!loading && !done && y + v.height >= cols.height - dp(500f)) page(false, query)
        }

        fun chip(name: String, strong: Boolean = false, run: () -> Unit) {
            val t = label(name, 13f, if (strong) 0xFF101216.toInt() else tint(accent))
            t.setPadding(dp(12f), 0, dp(12f), 0)
            t.background = round(if (strong) accent else skin.keyAlt, 14f)
            t.setOnClickListener { run() }
            chips.addView(t, LinearLayout.LayoutParams(-2, dp(30f)).apply { marginStart = dp(3f); marginEnd = dp(3f) })
        }
        chip("🔎 Search", true) { host.searchGifs() }
        chip("Typed text") {
            val q = host.draft().trim().split(Regex("\\s+")).takeLast(4).joinToString(" ")
            if (q.isEmpty()) host.note("Type a word first, then tap Typed text.") else page(true, q)
        }
        chip("Trending") { page(true, null) }
        for (q in listOf("lol", "yes", "no", "love", "wow", "sad", "thanks", "hi", "bye", "hug", "dance", "sorry", "congrats", "angry", "ok", "good night", "facepalm", "excited"))
            chip(q) { page(true, q) }

        col.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(chips) }, LinearLayout.LayoutParams(-1, dp(36f)))
        col.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        col.addView(label("Powered by GIPHY", 10f, skin.dim), LinearLayout.LayoutParams(-1, dp(18f)))
        body.addView(col)
        page(true, startQuery)
    }

    private fun pickGif(id: String, url: String, pageUrl: String) {
        if (id.isEmpty() || url.isEmpty()) return
        host.note("Sending GIF…")
        pool.execute {
            try {
                val dir = File(ctx.cacheDir, "gifs").apply { mkdirs() }
                dir.listFiles()?.sortedByDescending { it.lastModified() }?.drop(12)?.forEach { it.delete() }
                val f = File(dir, "$id.gif")
                if (!f.exists()) f.writeBytes(get(url))
                main.post { if (alive) { expanded = false; host.sendGif(f, pageUrl); host.close() } }
            } catch (e: Exception) {
                main.post { if (alive) host.note("GIF download failed. Check your internet.") }
            }
        }
    }

    // ------------------------------------------------------------------ clipboard

    private fun clipTab() {
        val list = Store.clips(ctx)
        if (list.isEmpty()) {
            body.addView(label(if (Store.flag(ctx, "cliphist")) "Text you copy shows up here." else "Clipboard history is off. Turn it on in the Subtext app.", 13.5f, skin.dim))
            return
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(4f), 0, dp(4f), dp(4f)) }
        for (clip in list) {
            val t = TextView(ctx).apply {
                text = clip
                textSize = 14f
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(skin.text)
                background = round(skin.card, 10f)
                setPadding(dp(12f), dp(9f), dp(12f), dp(9f))
                setOnClickListener { expanded = false; host.commit(clip); host.close() }
                setOnLongClickListener { Store.removeClip(ctx, clip); show(2); true }
            }
            col.addView(t, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6f) })
        }
        val clear = label("Clear all  ·  hold an item to delete it", 12f, skin.dim)
        clear.setOnClickListener { Store.clearClips(ctx); show(2) }
        col.addView(clear, LinearLayout.LayoutParams(-1, dp(34f)))
        body.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(col) })
    }
}
