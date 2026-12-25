package app.subtext

import android.app.job.JobScheduler
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Opens the real app and the real keyboard on simulated Android versions, so a crash at launch fails the build. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 31, 34])
class LaunchTest {
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()

    @org.junit.Test fun appOpensOnEveryTab() {
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        for (tab in listOf("AI", "Typing", "You", "Home")) {
            val t = views(a.window.decorView).filterIsInstance<TextView>().first { it.text.toString() == tab }
            t.performClick()
            assertTrue(tab, views(a.window.decorView).size > 20)
        }
    }

    /** Android 14 refuses a job that waits for a network unless the app holds this permission. It once stopped the app from opening. */
    @org.junit.Test fun networkJobHasItsPermission() {
        val c = RuntimeEnvironment.getApplication()
        val asked = c.packageManager.getPackageInfo(c.packageName, android.content.pm.PackageManager.GET_PERMISSIONS).requestedPermissions!!.toList()
        assertTrue(asked.contains("android.permission.ACCESS_NETWORK_STATE"))
        Updater.schedule(c)
        assertNotNull((c.getSystemService(Context.JOB_SCHEDULER_SERVICE) as JobScheduler).getPendingJob(7))
    }

    @org.junit.Test fun keyboardOpensInEveryKindOfBox() {
        val ime = Robolectric.buildService(SubtextIME::class.java).create().get()
        val v = ime.onCreateInputView()
        assertTrue(views(v).size > 10)
        assertEquals("no space under the space bar row", 0, v.paddingBottom)
        for (type in listOf(
            android.text.InputType.TYPE_CLASS_TEXT, android.text.InputType.TYPE_CLASS_NUMBER, android.text.InputType.TYPE_CLASS_PHONE,
            android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD, android.text.InputType.TYPE_NULL
        )) {
            val e = android.view.inputmethod.EditorInfo().apply { inputType = type; packageName = "com.example.chat" }
            ime.onStartInput(e, false)
            ime.onStartInputView(e, false)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            ime.onFinishInputView(true)
        }
        ime.onDestroy()
    }

    @org.junit.Test fun emojiSearchShowsResultsAsYouType() {
        val ime = Robolectric.buildService(SubtextIME::class.java).create().get()
        val v = ime.onCreateInputView()
        val e = android.view.inputmethod.EditorInfo().apply { inputType = android.text.InputType.TYPE_CLASS_TEXT; packageName = "com.example.chat" }
        ime.onStartInput(e, false); ime.onStartInputView(e, false)
        val keys = SubtextIME::class.java.getDeclaredField("keyListener").apply { isAccessible = true }.get(ime) as KeyListener
        Store.setNum(ime, "media_tab", 0)
        fun wait(what: String, ok: () -> Boolean) {
            for (i in 0 until 100) { org.robolectric.shadows.ShadowLooper.idleMainLooper(); if (ok()) return; Thread.sleep(50) }
            fail(what)
        }
        fun shown() = views(v).filter { it.isShown || it.visibility == View.VISIBLE }.filterIsInstance<TextView>()
        keys.onSwitch("emoji")
        wait("search bar") { views(v).any { it.contentDescription == "Search emoji" } }
        views(v).first { it.contentDescription == "Search emoji" }.performClick()
        wait("search box") { shown().any { it.text.toString().contains("SEARCH EMOJI") } }
        wait("dictionary") { EmojiFind.ready }
        for (c in "birtbday") keys.onChar(c.toString())
        wait("results") { shown().any { it.text.toString() == "🎂" } }
        assertTrue(shown().any { it.text.toString() == "birtbday▌" })
        keys.onEnter()
        assertFalse(shown().any { it.text.toString().contains("SEARCH EMOJI") })
        ime.onDestroy()
    }
}
