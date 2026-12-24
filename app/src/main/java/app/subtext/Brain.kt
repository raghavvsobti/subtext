package app.subtext

import java.io.InputStream

/** Loads everything autocorrect knows, from the app's own files. */
object Brain {
    private const val LM_WORDS = 41057

    fun load(tag: String, open: (String) -> InputStream) {
        open("names.txt").bufferedReader().useLines { Proper.load(it) }
        val ids = open("words.txt").bufferedReader().useLines { Glide.load(it, tag, LM_WORDS) }
        Glide.protect = Proper.guarded()
        if (!Pairs.ready) open("pairs.txt").bufferedReader().useLines { Pairs.load(it) }
        open("lm.bin").use { Lm.load(it, ids) }
    }
}
