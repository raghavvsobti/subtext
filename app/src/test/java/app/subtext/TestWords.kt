package app.subtext

import java.io.File

/** Loads the same files the keyboard loads, in the same way. */
object TestWords {
    private var done = false
    fun load() {
        if (done) return
        done = true
        val a = File("src/main/assets")
        Brain.load("en+hi") { File(a, it).inputStream() }
    }
}
