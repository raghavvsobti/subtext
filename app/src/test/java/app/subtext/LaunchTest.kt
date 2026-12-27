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
        Store.setNum(RuntimeEnvironment.getApplication(), "tour", 2)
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

    @org.junit.Test fun gearOpensTheApp() {
        val ime = Robolectric.buildService(SubtextIME::class.java).create().get()
        val v = ime.onCreateInputView()
        val e = android.view.inputmethod.EditorInfo().apply { inputType = android.text.InputType.TYPE_CLASS_TEXT; packageName = "com.example.chat" }
        ime.onStartInput(e, false); ime.onStartInputView(e, false)
        views(v).first { it.contentDescription == "Open Subtext settings" }.performClick()
        val i = org.robolectric.Shadows.shadowOf(RuntimeEnvironment.getApplication()).nextStartedActivity
        assertEquals("app.subtext.MainActivity", i.component!!.className)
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

    @org.junit.Test fun firstInstallGetsTheTourAndItSetsThemeAndSize() {
        val c = RuntimeEnvironment.getApplication()
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        fun all() = views(a.window.decorView)
        fun tap(s: String) = (all().filterIsInstance<TextView>().firstOrNull { it.text.toString() == s } ?: throw AssertionError("no \"$s\" on this page")).let { var v: View = it; while (!v.hasOnClickListeners()) v = v.parent as View; v.performClick() }
        tap("Show me around")
        tap("Free. Dinner at 8?")
        assertEquals(2, all().filterIsInstance<TextView>().count { it.text.toString() == "Free. Dinner at 8?" })
        tap("Next")
        tap("See the fix")
        assertTrue(all().filterIsInstance<TextView>().any { it.text.toString() == FIXED })
        tap("Next")
        all().first { it.contentDescription == "Pearl" }.performClick()
        assertEquals("pearl", Store.skin(c).id)
        tap("Use Pearl")
        assertEquals(1, all().filterIsInstance<KeysView>().size)
        tap("Tall")
        assertEquals(52, Store.num(c, "keyh", 0))
        tap("Right thumb")
        assertEquals(2, Store.num(c, "onehand", 0))
        tap("Both hands")
        // Leaving halfway: the tour comes back on the same page.
        val again = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertTrue(views(again.window.decorView).filterIsInstance<TextView>().any { it.text.toString() == "Which size feels right?" })
        tap("This feels right")
        tap("Later")
        @Suppress("DEPRECATION") a.onBackPressed()
        assertTrue(all().filterIsInstance<TextView>().any { it.text.toString() == "Turn on the keyboard" })
        tap("Later")
        // Everything the features need is listed, and one button asks for it.
        for (s in listOf("Photos, for screenshots", "SMS, for login codes", "Notifications, for app and email codes")) assertTrue(s, all().any { it is TextView && it.text.toString() == s })
        tap("Turn on all 3")
        val asked = org.robolectric.Shadows.shadowOf(a).lastRequestedPermission
        assertTrue(asked.requestedPermissions.contains(Shots.permission) && asked.requestedPermissions.contains(android.Manifest.permission.READ_SMS))
        org.robolectric.Shadows.shadowOf(c).grantPermissions(*asked.requestedPermissions)
        a.onRequestPermissionsResult(43, asked.requestedPermissions, IntArray(asked.requestedPermissions.size))
        assertEquals(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, org.robolectric.Shadows.shadowOf(a).nextStartedActivity.action)
        assertEquals(2, all().count { it is TextView && it.text.toString() == "Done" })
        assertTrue(all().any { it is TextView && it.text.toString() == "Turn it on" })
        tap("Later"); tap("Next")
        assertTrue(all().any { it is TextView && it.text.toString() == "Start using Subtext" })
        tap("Start using Subtext")
        assertTrue(all().any { it is TextView && it.text.toString() == "6 of 7 steps done" || it is TextView && it.text.toString() == "2 of 7 steps done" })
        assertTrue(all().filterIsInstance<TextView>().any { it.text.toString() == "Typing" })
        assertEquals(2, Store.num(c, "tour", 0))
        // Done once, it stays away.
        val later = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertFalse(views(later.window.decorView).filterIsInstance<TextView>().any { it.text.toString() == "Show me around" })
    }

    @org.junit.Test fun anUpdateDoesNotStartTheTour() {
        val c = RuntimeEnvironment.getApplication()
        org.robolectric.Shadows.shadowOf(c.packageManager).getInternalMutablePackageInfo(c.packageName).apply { firstInstallTime = 1000; lastUpdateTime = 2000 }
        val a = Robolectric.buildActivity(MainActivity::class.java).setup().get()
        assertFalse(views(a.window.decorView).filterIsInstance<TextView>().any { it.text.toString() == "Show me around" })
    }
}
