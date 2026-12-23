package app.subtext

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

enum class Provider(val id: String, val label: String, val keyHint: String, val keyUrl: String, val defaultModel: String) {
    CLAUDE("claude", "Claude", "sk-ant-…", "console.anthropic.com", "claude-haiku-5-5"),
    GEMINI("gemini", "Gemini", "AIza…", "aistudio.google.com", ""),
    GROK("grok", "Grok", "xai-…", "console.x.ai", "");

    companion object { fun of(id: String?): Provider = entries.firstOrNull { it.id == id } ?: CLAUDE }
}

/** One client for the three AI providers. Every structured request returns parsed JSON plus token counts. */
object Llm {
    /** Input and output tokens of the latest request. Output includes any reasoning tokens the provider bills. */
    @Volatile var lastIn = 0
    @Volatile var lastOut = 0

    class Image(val jpegBase64: String)

    private fun http(method: String, url: String, headers: Map<String, String>, body: JSONObject?, who: String, model: String): JSONObject {
        val con = URL(url).openConnection() as HttpURLConnection
        try {
            con.requestMethod = method
            con.connectTimeout = 15000
            con.readTimeout = 75000
            headers.forEach { con.setRequestProperty(it.key, it.value) }
            if (body != null) {
                con.doOutput = true
                con.setRequestProperty("content-type", "application/json")
                con.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = con.responseCode
            val stream = if (code in 200..299) con.inputStream else con.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = try {
                    val o = JSONObject(text)
                    val e = o.opt("error")
                    if (e is JSONObject) e.optString("message") else (e as? String ?: o.optString("message"))
                } catch (e: Exception) { "" }
                throw IOException(
                    when {
                        code == 401 || code == 403 -> "$who rejected the API key. Check it in the Subtext app. ${msg.take(80)}"
                        code == 404 -> "Model not found: $model. Pick another model in the Subtext app."
                        code == 429 -> "$who rate limit or no credit left. ${msg.take(90)}"
                        else -> "$who error $code. ${msg.take(110)}"
                    }.trim()
                )
            }
            return try { JSONObject(text) } catch (e: Exception) { throw IOException("Unreadable response from $who.") }
        } finally {
            con.disconnect()
        }
    }

    private fun looseJson(text: String, why: String): JSONObject {
        val a = text.indexOf('{')
        val b = text.lastIndexOf('}')
        if (a >= 0 && b > a) try { return JSONObject(text.substring(a, b + 1)) } catch (e: Exception) { }
        throw IOException(if (why.contains("max", true) || why.contains("length", true)) "The answer got cut off. Try again." else "Unreadable answer ($why): " + text.take(70))
    }

    // ------------------------------------------------------------------ public API

    /** Structured answer following `schema`. */
    fun askJson(p: Provider, key: String, model: String, system: String, user: String, schema: JSONObject, maxTokens: Int): JSONObject =
        when (p) {
            Provider.CLAUDE -> claude(key, model, system, user, null, schema, maxTokens).let { res ->
                val arr = res.optJSONArray("content") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (o.optString("type") == "tool_use") o.optJSONObject("input")?.let { return it }
                }
                looseJson(claudeText(res), res.optString("stop_reason", "?"))
            }
            Provider.GEMINI -> gemini(key, model, system, user, null, schema, maxTokens).let { looseJson(geminiText(it), geminiStop(it)) }
            Provider.GROK -> grok(key, model, system, user, null, schema, maxTokens).let { res ->
                val msg = res.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                val args = msg?.optJSONArray("tool_calls")?.optJSONObject(0)?.optJSONObject("function")?.optString("arguments")
                val why = res.optJSONArray("choices")?.optJSONObject(0)?.optString("finish_reason") ?: "?"
                looseJson(if (!args.isNullOrBlank()) args else msg?.optString("content") ?: "", why)
            }
        }

    /** Plain text answer. Optional image for screenshots. */
    fun askText(p: Provider, key: String, model: String, system: String?, user: String, image: Image?, maxTokens: Int): String =
        when (p) {
            Provider.CLAUDE -> claudeText(claude(key, model, system, user, image, null, maxTokens))
            Provider.GEMINI -> geminiText(gemini(key, model, system, user, image, null, maxTokens))
            Provider.GROK -> grok(key, model, system, user, image, null, maxTokens)
                .optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content") ?: ""
        }

    /** Model ids the key has access to, newest or most relevant first. */
    fun models(p: Provider, key: String): List<String> = when (p) {
        Provider.CLAUDE -> {
            val res = http("GET", "https://api.anthropic.com/v1/models?limit=100",
                mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"), null, p.label, "")
            ids(res.optJSONArray("data"), "id")
        }
        Provider.GEMINI -> {
            val res = http("GET", "https://generativelanguage.googleapis.com/v1beta/models?pageSize=200",
                mapOf("x-goog-api-key" to key), null, p.label, "")
            val arr = res.optJSONArray("models") ?: JSONArray()
            val out = ArrayList<String>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val methods = o.optJSONArray("supportedGenerationMethods")?.toString() ?: ""
                val id = o.optString("name").removePrefix("models/")
                val skip = listOf("embedding", "image", "tts", "audio", "live", "aqa", "veo", "imagen", "robotics", "computer-use")
                if (methods.contains("generateContent") && id.startsWith("gemini") && skip.none { id.contains(it) }) out.add(id)
            }
            out.sortedDescending()
        }
        Provider.GROK -> {
            val res = http("GET", "https://api.x.ai/v1/models", mapOf("Authorization" to "Bearer $key"), null, p.label, "")
            ids(res.optJSONArray("data"), "id").filter { !it.contains("imag") && !it.contains("video") }.sortedDescending()
        }
    }

    /** A cheap, fast default from a model list. */
    fun pickDefault(p: Provider, list: List<String>): String = when (p) {
        Provider.CLAUDE -> list.firstOrNull { it.contains("haiku") } ?: list.firstOrNull() ?: p.defaultModel
        Provider.GEMINI -> list.firstOrNull { it.contains("flash-lite") && !it.contains("preview") }
            ?: list.firstOrNull { it.contains("flash") && !it.contains("preview") }
            ?: list.firstOrNull { it.contains("flash") } ?: list.firstOrNull() ?: ""
        Provider.GROK -> list.firstOrNull { it.contains("fast") && it.contains("non-reasoning") }
            ?: list.firstOrNull { it.contains("fast") } ?: list.firstOrNull { it.contains("mini") } ?: list.firstOrNull() ?: ""
    }

    private fun ids(arr: JSONArray?, field: String): List<String> {
        val out = ArrayList<String>()
        if (arr != null) for (i in 0 until arr.length()) arr.optJSONObject(i)?.optString(field)?.takeIf { it.isNotBlank() }?.let { out.add(it) }
        return out
    }

    // ------------------------------------------------------------------ Claude

    private fun claude(key: String, model: String, system: String?, user: String, image: Image?, schema: JSONObject?, max: Int): JSONObject {
        val content: Any = if (image == null) user else JSONArray()
            .put(JSONObject().put("type", "image").put("source", JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", image.jpegBase64)))
            .put(JSONObject().put("type", "text").put("text", user))
        val body = JSONObject().put("model", model).put("max_tokens", max)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", content)))
        if (!system.isNullOrEmpty()) body.put("system", system)
        if (schema != null) {
            body.put("tools", JSONArray().put(JSONObject().put("name", "answer").put("description", "Submit the result.").put("input_schema", schema)))
            body.put("tool_choice", JSONObject().put("type", "tool").put("name", "answer"))
        }
        val res = http("POST", "https://api.anthropic.com/v1/messages",
            mapOf("x-api-key" to key, "anthropic-version" to "2023-06-01"), body, "Claude", model)
        res.optJSONObject("usage")?.let {
            lastIn = it.optInt("input_tokens") + it.optInt("cache_read_input_tokens") + it.optInt("cache_creation_input_tokens")
            lastOut = it.optInt("output_tokens")
        }
        return res
    }

    private fun claudeText(res: JSONObject): String {
        val arr = res.optJSONArray("content") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.takeIf { it.optString("type") == "text" }?.let { sb.append(it.optString("text")) }
        return sb.toString()
    }

    // ------------------------------------------------------------------ Gemini

    /** Gemini wants upper-case type names in its response schema. */
    fun geminiSchema(s: JSONObject): JSONObject {
        val out = JSONObject()
        for (k in s.keys()) {
            val v = s.get(k)
            when {
                k == "type" && v is String -> out.put(k, v.uppercase())
                k == "properties" && v is JSONObject -> {
                    val props = JSONObject()
                    for (pk in v.keys()) props.put(pk, geminiSchema(v.getJSONObject(pk)))
                    out.put(k, props)
                }
                k == "items" && v is JSONObject -> out.put(k, geminiSchema(v))
                else -> out.put(k, v)
            }
        }
        return out
    }

    private fun gemini(key: String, model: String, system: String?, user: String, image: Image?, schema: JSONObject?, max: Int): JSONObject {
        val parts = JSONArray()
        if (image != null) parts.put(JSONObject().put("inlineData", JSONObject().put("mimeType", "image/jpeg").put("data", image.jpegBase64)))
        parts.put(JSONObject().put("text", user))
        // Thinking models spend output budget on reasoning, so the cap needs headroom. It is a ceiling, not a cost.
        val cfg = JSONObject().put("maxOutputTokens", max + 4000)
        if (schema != null) cfg.put("responseMimeType", "application/json").put("responseSchema", geminiSchema(schema))
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
            .put("generationConfig", cfg)
        if (!system.isNullOrEmpty()) body.put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", system))))
        val res = http("POST", "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent",
            mapOf("x-goog-api-key" to key), body, "Gemini", model)
        res.optJSONObject("usageMetadata")?.let {
            lastIn = it.optInt("promptTokenCount")
            lastOut = maxOf(it.optInt("totalTokenCount") - lastIn, it.optInt("candidatesTokenCount"))
        }
        if (res.optJSONArray("candidates") == null) {
            val block = res.optJSONObject("promptFeedback")?.optString("blockReason") ?: ""
            throw IOException(if (block.isNotEmpty()) "Gemini blocked this request ($block)." else "Gemini returned no answer. Try again.")
        }
        return res
    }

    private fun geminiText(res: JSONObject): String {
        val parts = res.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts") ?: return ""
        val sb = StringBuilder()
        for (i in 0 until parts.length()) {
            val o = parts.optJSONObject(i) ?: continue
            if (!o.optBoolean("thought")) sb.append(o.optString("text"))
        }
        return sb.toString()
    }

    private fun geminiStop(res: JSONObject): String = res.optJSONArray("candidates")?.optJSONObject(0)?.optString("finishReason") ?: "?"

    // ------------------------------------------------------------------ Grok (OpenAI-style chat completions)

    private fun grok(key: String, model: String, system: String?, user: String, image: Image?, schema: JSONObject?, max: Int): JSONObject {
        val msgs = JSONArray()
        if (!system.isNullOrEmpty()) msgs.put(JSONObject().put("role", "system").put("content", system))
        val content: Any = if (image == null) user else JSONArray()
            .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64," + image.jpegBase64)))
            .put(JSONObject().put("type", "text").put("text", user))
        msgs.put(JSONObject().put("role", "user").put("content", content))
        val body = JSONObject().put("model", model).put("messages", msgs).put("max_tokens", max + 3000)
        if (schema != null) {
            body.put("tools", JSONArray().put(JSONObject().put("type", "function").put("function",
                JSONObject().put("name", "answer").put("description", "Submit the result.").put("parameters", schema))))
            body.put("tool_choice", JSONObject().put("type", "function").put("function", JSONObject().put("name", "answer")))
        }
        val res = http("POST", "https://api.x.ai/v1/chat/completions", mapOf("Authorization" to "Bearer $key"), body, "Grok", model)
        res.optJSONObject("usage")?.let {
            lastIn = it.optInt("prompt_tokens")
            lastOut = maxOf(it.optInt("total_tokens") - lastIn, it.optInt("completion_tokens"))
        }
        return res
    }
}
