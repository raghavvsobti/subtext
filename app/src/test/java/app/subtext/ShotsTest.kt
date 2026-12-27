package app.subtext

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.shadows.ShadowLooper

/** From a saved screenshot to the Paste offer above the keys, on simulated phones with every kind of photo access. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31, 34])
class ShotsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val sdk get() = android.os.Build.VERSION.SDK_INT

    class Row(val id: Long, val at: Long, val path: String, val name: String)
    class Gallery : ContentProvider() {
        override fun onCreate() = true
        override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor {
            val c = MatrixCursor(p!!)
            for (r in rows.filter { it.at >= a!![0].toLong() }.sortedByDescending { it.at }) c.addRow(arrayOf<Any?>(r.id, r.at, "image/jpeg", r.path, r.name))
            return c
        }
        override fun getType(u: Uri) = "image/jpeg"
        override fun insert(u: Uri, v: ContentValues?): Uri? = null
        override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
        override fun update(u: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0
    }
    companion object { var rows = listOf<Row>() }

    private fun now() = System.currentTimeMillis() / 1000
    private fun views(v: View): List<View> = listOf(v) + if (v is ViewGroup) (0 until v.childCount).flatMap { views(v.getChildAt(it)) } else emptyList()
    private fun shown(v: View) = views(v).filterIsInstance<TextView>().map { it.text.toString() }

    @Before fun gallery() { rows = emptyList(); ShadowContentResolver.registerProviderInternal("media", Robolectric.buildContentProvider(Gallery::class.java).create().get()) }

    private fun open(ime: SubtextIME, pkg: String = "com.whatsapp") {
        val e = EditorInfo().apply { inputType = 1; packageName = pkg }
        ime.onStartInput(e, false); ime.onStartInputView(e, false)
        repeat(20) { Thread.sleep(20); ShadowLooper.idleMainLooper() }
    }

    private fun keyboard(): Pair<SubtextIME, View> { val ime = Robolectric.buildService(SubtextIME::class.java).create().get(); return ime to ime.onCreateInputView() }

    @Test fun aFreshScreenshotIsOffered() {
        shadowOf(app).grantPermissions(Shots.permission)
        rows = listOf(Row(5, now() - 5, "DCIM/Camera/", "20261227.jpg"), Row(4, now() - 20, "DCIM/Screenshots/", "Screenshot_20261227_160401_WhatsApp.jpg"))
        val (ime, v) = keyboard()
        open(ime)
        assertTrue(shown(v).toString(), shown(v).contains("Screenshot, now"))
        ime.onDestroy()
    }

    @Test fun oneSavedWhileTheKeyboardIsOpenIsOffered() {
        shadowOf(app).grantPermissions(Shots.permission)
        val (ime, v) = keyboard()
        open(ime)
        assertFalse(shown(v).any { it.startsWith("Screenshot,") })
        rows = listOf(Row(9, now(), "Pictures/Screenshots/", "Screenshot_1.png"))
        app.contentResolver.notifyChange(Uri.parse("content://media/external/images/media/9"), null)
        ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS)
        repeat(20) { Thread.sleep(20); ShadowLooper.idleMainLooper() }
        assertTrue(shown(v).toString(), shown(v).any { it.startsWith("Screenshot,") })
        ime.onDestroy()
    }

    @Test fun oldOnesAndPhotosAreNot() {
        shadowOf(app).grantPermissions(Shots.permission)
        rows = listOf(Row(5, now() - 5, "DCIM/Camera/", "20261227.jpg"), Row(4, now() - 900, "DCIM/Screenshots/", "Screenshot_1.jpg"))
        val (ime, v) = keyboard()
        open(ime)
        assertFalse(shown(v).any { it.startsWith("Screenshot,") })
        ime.onDestroy()
    }

    @Test fun withoutAccessTheKeyboardSaysSoOnceADay() {
        if (sdk >= 34) shadowOf(app).grantPermissions("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
        assertEquals(if (sdk >= 34) Shots.Access.SOME else Shots.Access.NONE, Shots.access(app))
        val (ime, v) = keyboard()
        open(ime)
        assertTrue(shown(v).toString(), shown(v).contains("Allow photos"))
        assertTrue(shown(v).contains("Screenshots off"))
        (views(v).first { it is TextView && it.text.toString() == "Allow photos" }).performClick()
        val i = shadowOf(app).nextStartedActivity
        assertEquals("photos", i.getStringExtra("ask"))
        ime.onFinishInputView(true)
        open(ime)
        assertFalse(shown(v).contains("Allow photos"))
        ime.onDestroy()
    }

    @Test fun theAppAsksForPhotosWhenSentByTheKeyboard() {
        Store.setNum(app, "tour", 2)
        val a = Robolectric.buildActivity(MainActivity::class.java, android.content.Intent().putExtra("ask", "photos")).setup().get()
        assertTrue(shown(a.window.decorView).contains("Recent screenshot"))
        assertTrue(shown(a.window.decorView).contains("○ Photo access: off"))
        assertEquals(Shots.permission, shadowOf(a).lastRequestedPermission.requestedPermissions[0])
    }
}
