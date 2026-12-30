package app.subtext

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

object Store {
    private const val ALIAS = "subtext_api_key"
    private const val MANUAL_TTL = 15 * 60 * 1000L

    fun prefs(c: Context): SharedPreferences = c.applicationContext.getSharedPreferences("subtext", Context.MODE_PRIVATE)

    // ---- API key, encrypted with a key held in the Android Keystore ----
    private fun secret(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        kg.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return kg.generateKey()
    }

    private fun keyName(p: Provider) = if (p == Provider.CLAUDE) "key" else "key_" + p.id

    /** Stores a secret encrypted with a key held in the Android Keystore. */
    fun setSecret(c: Context, name: String, value: String) {
        if (value.isBlank()) { prefs(c).edit().remove(name).apply(); return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secret())
        val blob = cipher.iv + cipher.doFinal(value.trim().toByteArray(Charsets.UTF_8))
        prefs(c).edit().putString(name, Base64.encodeToString(blob, Base64.NO_WRAP)).apply()
    }

    fun secretOf(c: Context, name: String): String {
        val enc = prefs(c).getString(name, null) ?: return ""
        return try {
            val blob = Base64.decode(enc, Base64.NO_WRAP)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, blob, 0, 12))
            String(cipher.doFinal(blob, 12, blob.size - 12), Charsets.UTF_8)
        } catch (e: Exception) { "" }
    }

    fun setKey(c: Context, p: Provider, key: String) = setSecret(c, keyName(p), key)
    fun key(c: Context, p: Provider = provider(c)): String = secretOf(c, keyName(p))

    fun hasKey(c: Context, p: Provider = provider(c)) = prefs(c).contains(keyName(p))

    fun provider(c: Context): Provider = Provider.of(prefs(c).getString("provider", "claude"))
    fun setProvider(c: Context, p: Provider) = prefs(c).edit().putString("provider", p.id).apply()
    private fun modelName(p: Provider) = if (p == Provider.CLAUDE) "model" else "model_" + p.id
    fun model(c: Context, p: Provider = provider(c)): String = prefs(c).getString(modelName(p), p.defaultModel) ?: p.defaultModel
    fun setModel(c: Context, p: Provider, m: String) = prefs(c).edit().putString(modelName(p), m.trim()).apply()
    fun modelList(c: Context, p: Provider): List<String> = str(c, "models_" + p.id).split('\n').filter { it.isNotBlank() }
    fun setModelList(c: Context, p: Provider, l: List<String>) = setStr(c, "models_" + p.id, l.joinToString("\n"))

    // ---- simple settings ----
    fun mode(c: Context): Mode = Mode.of(prefs(c).getString("mode", "auto"))
    fun setMode(c: Context, m: Mode) = prefs(c).edit().putString("mode", m.id).apply()
    fun heat(c: Context): Int = prefs(c).getInt("heat", 2).coerceIn(1, 5)
    fun setHeat(c: Context, h: Int) = prefs(c).edit().putInt("heat", h.coerceIn(1, 5)).apply()
    fun learnVoice(c: Context): Boolean = prefs(c).getBoolean("learn", true)
    fun setLearnVoice(c: Context, on: Boolean) = prefs(c).edit().putBoolean("learn", on).apply()
    fun useMemory(c: Context): Boolean = prefs(c).getBoolean("usemem", true)
    fun setUseMemory(c: Context, on: Boolean) = prefs(c).edit().putBoolean("usemem", on).apply()

    fun flag(c: Context, name: String, def: Boolean = true): Boolean = when {
        name == "confirm" -> PlayShareConsent.requiresConfirmation(BuildConfig.PLAY_STORE, prefs(c).getBoolean(name, def))
        BuildConfig.PLAY_STORE && name in setOf("otp", "shots", "upd_auto") -> false
        else -> prefs(c).getBoolean(name, def)
    }
    fun setFlag(c: Context, name: String, on: Boolean) = prefs(c).edit().putBoolean(name, on).apply()
    fun keySize(c: Context): Int = prefs(c).getInt("keysize", 1).coerceIn(0, 2)
    fun setKeySize(c: Context, v: Int) = prefs(c).edit().putInt("keysize", v.coerceIn(0, 2)).apply()

    fun str(c: Context, name: String, def: String = ""): String = prefs(c).getString(name, def) ?: def
    fun setStr(c: Context, name: String, v: String) = prefs(c).edit().putString(name, v.trim()).apply()
    fun num(c: Context, name: String, def: Int): Int = prefs(c).getInt(name, def)
    fun setNum(c: Context, name: String, v: Int) = prefs(c).edit().putInt(name, v).apply()
    /** 0 off, 1 soft, 2 medium, 3 strong. Falls back to the old on/off switch. */
    fun haptic(c: Context): Int = num(c, "haptic", -1).let { if (it < 0) (if (flag(c, "vibrate")) 1 else 0) else it.coerceIn(0, 3) }
    fun skin(c: Context): Skin = Skin.of(str(c, "skin", "midnight"))
    fun snippets(c: Context): List<String> = str(c, "snippets").lines().map { it.trim() }.filter { it.isNotEmpty() }

    // ---- Clipboard history and recent emoji
    private fun strList(c: Context, name: String): List<String> {
        val arr = try { JSONArray(prefs(c).getString(name, "[]")) } catch (e: Exception) { JSONArray() }
        return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotEmpty() }
    }
    private fun setStrList(c: Context, name: String, l: List<String>) {
        val arr = JSONArray()
        l.forEach { arr.put(it) }
        prefs(c).edit().putString(name, arr.toString()).apply()
    }
    fun clips(c: Context): List<String> = strList(c, "clips")
    fun addClip(c: Context, text: String) {
        val t = text.trim()
        if (t.isEmpty() || t.length > 3000 || !flag(c, "cliphist")) return
        setStrList(c, "clips", (listOf(t) + clips(c).filter { it != t }).take(25))
    }
    fun removeClip(c: Context, text: String) = setStrList(c, "clips", clips(c).filter { it != text })
    fun clearClips(c: Context) = setStrList(c, "clips", emptyList())
    fun recentEmoji(c: Context): List<String> = strList(c, "emo")
    fun addRecentEmoji(c: Context, e: String) = setStrList(c, "emo", (listOf(e) + recentEmoji(c).filter { it != e }).take(40))

    // ---- Usage meter
    private fun today(): String = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US).format(java.util.Date())
    /** Price for a model: the user's override first, then the built-in table. */
    fun price(c: Context, model: String): Pair<Double, Double>? =
        Pricing.parse(str(c, "price_" + model)) ?: Pricing.builtIn(model)
    fun setPrice(c: Context, model: String, v: String) = setStr(c, "price_" + model, v)
    fun aed(c: Context): Boolean = flag(c, "aed", false)

    /** Records one request. Returns its cost in USD, or -1 when the model has no known price. */
    fun addUsage(c: Context, p: Provider, model: String, tin: Int, tout: Int): Double {
        val pr = prefs(c)
        val d = today()
        val same = pr.getString("u_day", "") == d
        val pc = price(c, model)
        val usd = if (pc == null) -1.0 else Pricing.cost(pc, tin, tout)
        val micro = if (usd < 0) 0L else Math.round(usd * 1_000_000)
        val e = pr.edit().putString("u_day", d)
            .putInt("u_req_d", (if (same) pr.getInt("u_req_d", 0) else 0) + 1)
            .putInt("u_tok_d", (if (same) pr.getInt("u_tok_d", 0) else 0) + tin + tout)
            .putInt("u_req", pr.getInt("u_req", 0) + 1)
            .putLong("u_tok", pr.getLong("u_tok", 0) + tin + tout)
        if (!same) for (q in Provider.entries) e.remove("cost_d_" + q.id).remove("req_d_" + q.id)
        e.putLong("cost_d_" + p.id, (if (same) pr.getLong("cost_d_" + p.id, 0) else 0) + micro)
            .putLong("cost_t_" + p.id, pr.getLong("cost_t_" + p.id, 0) + micro)
            .putInt("req_d_" + p.id, (if (same) pr.getInt("req_d_" + p.id, 0) else 0) + 1)
            .putInt("req_t_" + p.id, pr.getInt("req_t_" + p.id, 0) + 1)
        if (pc == null) e.putInt("unpriced", pr.getInt("unpriced", 0) + 1)
        e.apply()
        return usd
    }

    /** USD today, USD all time, requests today, requests all time, for one provider. */
    fun spend(c: Context, p: Provider): DoubleArray {
        val pr = prefs(c)
        val same = pr.getString("u_day", "") == today()
        return doubleArrayOf(
            if (same) pr.getLong("cost_d_" + p.id, 0) / 1_000_000.0 else 0.0,
            pr.getLong("cost_t_" + p.id, 0) / 1_000_000.0,
            if (same) pr.getInt("req_d_" + p.id, 0).toDouble() else 0.0,
            pr.getInt("req_t_" + p.id, 0).toDouble()
        )
    }
    fun unpriced(c: Context): Int = prefs(c).getInt("unpriced", 0)

    fun addSaved(c: Context) = prefs(c).edit().putInt("u_saved", prefs(c).getInt("u_saved", 0) + 1).apply()
    /** requests today, tokens today, requests total, tokens total, requests answered from cache */
    fun usage(c: Context): LongArray {
        val p = prefs(c)
        val same = p.getString("u_day", "") == today()
        return longArrayOf(
            if (same) p.getInt("u_req_d", 0).toLong() else 0, if (same) p.getInt("u_tok_d", 0).toLong() else 0,
            p.getInt("u_req", 0).toLong(), p.getLong("u_tok", 0), p.getInt("u_saved", 0).toLong()
        )
    }
    fun resetUsage(c: Context) {
        val e = prefs(c).edit().remove("u_day").remove("u_req_d").remove("u_tok_d").remove("u_req").remove("u_tok").remove("u_saved").remove("unpriced")
        for (q in Provider.entries) e.remove("cost_d_" + q.id).remove("cost_t_" + q.id).remove("req_d_" + q.id).remove("req_t_" + q.id)
        e.apply()
    }

    // ---- Words the user types often
    fun userWords(c: Context): HashMap<String, Int> {
        val out = HashMap<String, Int>()
        try {
            val o = org.json.JSONObject(str(c, "uwords", "{}"))
            for (k in o.keys()) out[k] = o.optInt(k)
        } catch (e: Exception) { }
        return out
    }
    fun setUserWords(c: Context, m: Map<String, Int>) {
        val o = org.json.JSONObject()
        m.entries.sortedByDescending { it.value }.take(600).forEach { o.put(it.key, it.value) }
        prefs(c).edit().putString("uwords", o.toString()).apply()
    }

    /** Names learned on this phone: lowercase to written form. */
    fun userNames(c: Context): Map<String, String> =
        (prefs(c).getString("user_names", "") ?: "").split('\n').filter { it.isNotBlank() }.associateBy { it.lowercase() }
    fun setUserNames(c: Context, m: Map<String, String>) = prefs(c).edit().putString("user_names", m.values.toList().takeLast(600).joinToString("\n")).apply()

    fun userPairs(c: Context): Map<String, Int> {
        val out = HashMap<String, Int>()
        try { val o = org.json.JSONObject(str(c, "upairs", "{}")); for (k in o.keys()) out[k] = o.optInt(k) } catch (e: Exception) { }
        return out
    }
    fun setUserPairs(c: Context, m: Map<String, Int>) {
        val o = org.json.JSONObject()
        m.entries.sortedByDescending { it.value }.take(2500).forEach { o.put(it.key, it.value) }
        prefs(c).edit().putString("upairs", o.toString()).apply()
    }

    // ---- My Voice: samples of the user's own messages ----
    fun voice(c: Context): List<String> {
        val arr = try { JSONArray(prefs(c).getString("voice", "[]")) } catch (e: Exception) { JSONArray() }
        return (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
    }

    fun setVoice(c: Context, list: List<String>) {
        val arr = JSONArray()
        list.map { it.trim() }.filter { it.isNotEmpty() }.distinct().takeLast(80).forEach { arr.put(it) }
        prefs(c).edit().putString("voice", arr.toString()).apply()
    }

    fun learn(c: Context, mine: List<String>) {
        if (!learnVoice(c)) return
        val fresh = mine.map { it.trim() }.filter { it.length in 3..160 }
        if (fresh.isEmpty()) return
        setVoice(c, voice(c) + fresh)
    }

    // ---- Contact memory ----
    private const val MEM = "mem:"
    fun memKey(pkg: String?, title: String): String? = if (title.isBlank()) null else (pkg ?: "") + "|" + title.trim().lowercase()
    fun memory(c: Context, k: String?): String = if (k == null) "" else prefs(c).getString(MEM + k, "") ?: ""
    fun setMemory(c: Context, k: String?, v: String) {
        if (k == null) return
        if (v.isBlank()) prefs(c).edit().remove(MEM + k).apply()
        else prefs(c).edit().putString(MEM + k, v.trim().take(500)).apply()
    }
    fun memories(c: Context): Map<String, String> =
        prefs(c).all.filterKeys { it.startsWith(MEM) }.map { it.key.removePrefix(MEM) to (it.value as? String ?: "") }.toMap()
    fun clearMemories(c: Context) {
        val e = prefs(c).edit()
        prefs(c).all.keys.filter { it.startsWith(MEM) }.forEach { e.remove(it) }
        e.apply()
    }

    // ---- Chat shared in from a screenshot or pasted text ----
    fun setManual(c: Context, text: String) =
        prefs(c).edit().putString("manual", text).putLong("manual_at", System.currentTimeMillis()).apply()
    fun manual(c: Context): String? {
        val p = prefs(c)
        if (System.currentTimeMillis() - p.getLong("manual_at", 0) > MANUAL_TTL) return null
        return p.getString("manual", null)?.takeIf { it.isNotBlank() }
    }
    fun clearManual(c: Context) = prefs(c).edit().remove("manual").remove("manual_at").apply()
}
