package app.subtext

/** What autocorrect is doing right now, shown in the Subtext app so problems can be seen instead of guessed. */
object Diag {
    @Volatile var field = "Open the keyboard in the box below to check."
    @Volatile var spell = "not started"
    @Volatile var last = ""
}
