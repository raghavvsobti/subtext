package app.subtext
import org.junit.Assert.assertEquals
import org.junit.Test
class PlayShareConsentTest {
    @Test fun cancelDoesNotInvokeProvider() {
        var calls = 0
        val fabricatedSend: () -> Unit = { calls++ }
        PlayShareConsent.run(false, fabricatedSend)
        assertEquals(0, calls)
        PlayShareConsent.run(true, fabricatedSend)
        assertEquals(1, calls)
    }
}
