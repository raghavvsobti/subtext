package app.subtext

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Reads the text visible in the open chat. It does nothing on its own:
 * the keyboard asks for a snapshot when the user taps Reply, Decode or Check.
 */
class ChatReaderService : AccessibilityService() {
    companion object {
        @Volatile var instance: ChatReaderService? = null
    }

    override fun onServiceConnected() { instance = this }

    /** Turns the reader off, e.g. before opening a banking app that refuses accessibility services. */
    fun turnOff() { instance = null; disableSelf() }
    override fun onUnbind(intent: android.content.Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onDestroy() { instance = null; super.onDestroy() }
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event?.eventType != AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED || !Store.flag(this, "otp")) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        val text = (event.parcelableData as? android.app.Notification)?.let { notificationText(it) } ?: event.text.joinToString(" ")
        val code = Otp.find(text) ?: return
        Otp.post(code, appLabel(this, pkg), System.currentTimeMillis())
    }
    override fun onInterrupt() {}

    fun snapshot(pkg: String?): Parsed? {
        if (pkg == null || pkg == packageName || ChatParse.blocked(pkg)) return null
        val root = findRoot(pkg) ?: return null
        val nodes = ArrayList<TextNode>()
        try { walk(root, nodes, 0) } catch (e: Exception) { /* tree changed mid-read */ }
        val dm = resources.displayMetrics
        return ChatParse.parse(nodes, dm.widthPixels, dm.heightPixels, 200, 100_000)
    }

    /** All visible text on the screen, top to bottom. Used for starters, e.g. a dating profile. */
    fun screenText(pkg: String?, maxChars: Int): String {
        if (pkg == null || pkg == packageName || ChatParse.blocked(pkg)) return ""
        val root = findRoot(pkg) ?: return ""
        val nodes = ArrayList<TextNode>()
        try { walk(root, nodes, 0) } catch (e: Exception) { }
        val seen = HashSet<String>()
        val sb = StringBuilder()
        for (n in nodes.filter { !it.editable }.sortedWith(compareBy({ it.top }, { it.left }))) {
            val t = n.text.trim().replace('\n', ' ')
            if (t.length < 2 || ChatParse.isNoise(t) || !seen.add(t)) continue
            if (sb.length + t.length > maxChars) break
            sb.append(t).append('\n')
        }
        return sb.toString().trim()
    }

    private fun findList(pkg: String): AccessibilityNodeInfo? {
        val root = findRoot(pkg) ?: return null
        var best: AccessibilityNodeInfo? = null
        var bestArea = 0
        val r = Rect()
        fun walkList(n: AccessibilityNodeInfo?, d: Int) {
            if (n == null || d > 40) return
            if (n.isScrollable && n.isVisibleToUser) {
                n.getBoundsInScreen(r)
                val a = r.width() * r.height()
                if (a > bestArea) { bestArea = a; best = n }
            }
            for (i in 0 until n.childCount) walkList(n.getChild(i), d + 1)
        }
        try { walkList(root, 0) } catch (e: Exception) { }
        return best
    }

    /**
     * Scrolls the chat up page by page and collects up to `want` messages, oldest first.
     * Puts the chat back where it was afterwards. Runs on a background thread.
     */
    fun collect(pkg: String?, want: Int, progress: (Int) -> Unit, cancelled: () -> Boolean): Parsed? {
        if (pkg == null) return null
        val first = snapshot(pkg) ?: return null
        var acc: List<Line> = first.lines
        var title = first.title
        var last = first.lines
        var scrolls = 0
        try {
            while (acc.size < want && scrolls < 80 && !cancelled()) {
                val list = findList(pkg) ?: break
                if (!list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) break
                scrolls++
                Thread.sleep(450)
                val snap = snapshot(pkg) ?: break
                if (snap.lines == last) break // reached the top
                last = snap.lines
                if (title.isEmpty()) title = snap.title
                acc = ChatParse.merge(snap.lines, acc)
                progress(minOf(acc.size, want))
            }
        } finally {
            var back = 0
            while (back < scrolls + 3) {
                val list = findList(pkg) ?: break
                if (!list.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) break
                back++
                try { Thread.sleep(90) } catch (e: InterruptedException) { break }
            }
        }
        return Parsed(title, acc.takeLast(want))
    }

    private fun findRoot(pkg: String): AccessibilityNodeInfo? {
        try {
            for (w in windows) {
                if (w.type != AccessibilityWindowInfo.TYPE_APPLICATION) continue
                val r = w.root ?: continue
                if (r.packageName?.toString() == pkg) return r
            }
        } catch (e: Exception) { }
        val r = rootInActiveWindow ?: return null
        return if (r.packageName?.toString() == pkg) r else null
    }

    private fun walk(n: AccessibilityNodeInfo?, out: MutableList<TextNode>, depth: Int) {
        if (n == null || depth > 60 || out.size > 1200) return
        if (n.isPassword) return
        if (!n.isVisibleToUser) return
        val t = n.text
        if (!t.isNullOrBlank()) {
            val r = Rect()
            n.getBoundsInScreen(r)
            out.add(TextNode(t.toString(), r.left, r.top, r.right, r.bottom, n.isEditable))
        }
        for (i in 0 until n.childCount) walk(n.getChild(i), out, depth + 1)
    }
}
