package app.subtext

/** Learns from text you paste: your names, your words, and which words you use together. Nothing leaves the phone. */
object Teach {
    class Result(val names: List<String>, val words: List<String>, val pairs: List<Pair<String, String>>)

    fun read(raw: String): Result {
        val text = raw.replace(Regex("\\S*(?:://|www\\.|@)\\S*"), " . ")
        val names = LinkedHashMap<String, String>()
        val count = LinkedHashMap<String, Int>()
        val pairs = ArrayList<Pair<String, String>>()
        val all = Regex("[A-Za-z]+(?:'[A-Za-z]+)*").findAll(text).count()
        for (part in text.split(Regex("[.!?;:\\n]+"))) {
            var prev: String? = null
            for (m in Regex("\\S+").findAll(part)) {
                val w = m.value.trim(',', '"', '(', ')', '“', '”', '*', '…')
                if (w.length !in 1..20 || w.any { !(it in 'a'..'z' || it in 'A'..'Z' || it == '\'') }) { prev = null; continue }
                val low = w.lowercase()
                if (w.length >= 2 && !Glide.known(low) && !Proper.isName(low) && AutoFix.fix(low) == null) {
                    if (w.length >= 3 && w[0].isUpperCase() && w.drop(1).all { it.isLowerCase() }) names[low] = w
                    else count[low] = (count[low] ?: 0) + 1
                }
                if (prev != null) pairs.add(prev to low)
                prev = low
            }
        }
        // In a long text a new word counts when it appears twice, since a single one could be a typo. A short list is deliberate.
        val words = count.filter { (w, n) -> w !in names && (all <= 15 || n >= 2) }.keys.toList()
        return Result(names.values.toList(), words, pairs)
    }
}
