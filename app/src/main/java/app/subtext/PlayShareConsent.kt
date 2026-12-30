package app.subtext

/** ShareActivity only passes true from the explicit Play dialog's Send button. */
object PlayShareConsent {
    /** A previous sideload preference must never silently disable Play consent. */
    fun requiresConfirmation(play: Boolean, savedPreference: Boolean) = play || savedPreference
    fun run(confirmed: Boolean, send: () -> Unit) {
        if (confirmed) send()
    }
}
