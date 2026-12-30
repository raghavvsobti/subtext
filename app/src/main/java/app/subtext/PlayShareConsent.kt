package app.subtext

/** ShareActivity only passes true from the explicit Play dialog's Send button. */
object PlayShareConsent {
    fun run(confirmed: Boolean, send: () -> Unit) {
        if (confirmed) send()
    }
}
