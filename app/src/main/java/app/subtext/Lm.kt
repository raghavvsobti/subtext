package app.subtext

import java.io.DataInputStream
import java.io.InputStream

/**
 * The language model: how likely a word is after the two before it. Trained on 490 million words of conversation,
 * English and Hinglish together, and stored as hashed tables so it stays small. Everything runs on the phone.
 * Built by tools/train, see its README.
 */
object Lm {
    const val START = 0
    const val UNK = 1
    const val NUM = 2
    const val NAME = 3

    private var n = 0
    private var uniP = ByteArray(0)
    private var uniB = ByteArray(0)
    private var f2 = ShortArray(0)
    private var p2 = ByteArray(0)
    private var b2 = ByteArray(0)
    private var f3 = ShortArray(0)
    private var p3 = ByteArray(0)
    private var ids = HashMap<String, Int>()
    @Volatile var ready = false

    /** `vocab` maps a word to its number. Words outside the model map to UNK or NAME. */
    fun load(input: InputStream, vocab: HashMap<String, Int>) {
        val d = DataInputStream(input.buffered(1 shl 16))
        require(d.readInt() == 0x53544C31) { "not a language model" }
        val count = d.readInt(); val c2 = d.readInt(); val c3 = d.readInt()
        fun bytes(k: Int) = ByteArray(k).also { d.readFully(it) }
        fun shorts(k: Int): ShortArray { val b = bytes(k * 2); return ShortArray(k) { ((b[it * 2].toInt() and 255 shl 8) or (b[it * 2 + 1].toInt() and 255)).toShort() } }
        uniP = bytes(count); uniB = bytes(count)
        f2 = shorts(c2); p2 = bytes(c2); b2 = bytes(c2)
        f3 = shorts(c3); p3 = bytes(c3)
        n = count
        ids = vocab
        ready = true
    }

    fun id(w: String): Int = ids[w] ?: UNK

    private fun hash(k0: Long): Int {
        var k = k0 * -7046029254386353131L
        k = k xor (k ushr 32)
        k *= -2960836687051489901L
        k = k xor (k ushr 32)
        return k.toInt()
    }

    private fun find(k: Long, f: ShortArray): Int {
        if (f.isEmpty()) return -1
        val t = ((hash(k) ushr 16) or 1).toShort()
        var i = (((hash(k xor 0x5bd1e995L).toLong() and 0xFFFFFFFFL) * f.size) ushr 32).toInt()
        while (f[i] != 0.toShort()) {
            if (f[i] == t) return i
            if (++i == f.size) i = 0
        }
        return -1
    }

    private fun prob(b: Byte) = -(b.toInt() and 255) / 30f
    private fun back(b: Byte) = -((b.toInt() and 255) - 60) / 60f

    /** log10 of how common the word is on its own. */
    fun uni(c: Int): Float = if (c < n) prob(uniP[c]) else -8f

    /** log10 P(c | b). */
    fun bi(b: Int, c: Int): Float {
        val i = find((b.toLong() shl 16) or c.toLong(), f2)
        return if (i >= 0) prob(p2[i]) else back(uniB[b]) + uni(c)
    }

    /** log10 P(c | a b). `a` is -1 when `b` opens the sentence. */
    fun tri(a: Int, b: Int, c: Int): Float {
        if (a < 0 || b == START) return bi(b, c)
        val i = find((a.toLong() shl 32) or (b.toLong() shl 16) or c.toLong(), f3)
        if (i >= 0) return prob(p3[i])
        val j = find((a.toLong() shl 16) or b.toLong(), f2)
        return (if (j >= 0) back(b2[j]) else 0f) + bi(b, c)
    }
}
