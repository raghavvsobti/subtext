package app.subtext

import java.util.Locale

/**
 * Published API list prices, USD per 1 million tokens (input, output), checked December 2026.
 * Matched by model id. The user can override any model's price in the app.
 */
object Pricing {
    /** Most specific match first. */
    private val table: List<Triple<String, Double, Double>> = listOf(
        // Claude
        Triple("haiku-5-5", 0.10, 0.50),
        Triple("sonnet-5-5", 2.0, 10.0),
        Triple("opus-5-5", 4.0, 20.0),
        Triple("sonnet-5", 2.0, 10.0),
        Triple("opus-5", 5.0, 25.0),
        Triple("fable", 10.0, 50.0),
        Triple("haiku-4-5", 1.0, 5.0),
        // Gemini
        Triple("gemini-3.5-flash", 1.50, 9.0),
        Triple("gemini-3.1-flash-lite", 0.25, 1.50),
        Triple("gemini-3.1-pro", 2.0, 12.0),
        Triple("gemini-3-flash", 0.50, 3.0),
        Triple("gemini-2.5-pro", 1.25, 10.0),
        Triple("gemini-2.5-flash-lite", 0.10, 0.40),
        Triple("gemini-2.5-flash", 0.30, 2.50),
        Triple("gemini-2.0-flash-lite", 0.075, 0.30),
        Triple("gemini-2.0-flash", 0.10, 0.40),
        // Grok
        Triple("grok-4-fast", 0.20, 0.50),
        Triple("grok-4.7", 2.0, 6.0), Triple("grok-4-7", 2.0, 6.0),
        Triple("grok-4.6", 2.0, 6.0), Triple("grok-4-6", 2.0, 6.0),
        Triple("grok-4.5", 2.0, 6.0), Triple("grok-4-5", 2.0, 6.0),
        Triple("grok-4.3", 1.25, 2.50), Triple("grok-4-3", 1.25, 2.50),
        Triple("grok-4.20", 2.0, 6.0), Triple("grok-4-20", 2.0, 6.0),
    )

    /** (input, output) USD per 1M tokens from the built-in table, or null. */
    fun builtIn(model: String): Pair<Double, Double>? {
        val m = model.lowercase()
        return table.firstOrNull { m.contains(it.first) }?.let { it.second to it.third }
    }

    fun parse(s: String): Pair<Double, Double>? {
        val parts = s.split(',', '/', ' ').map { it.trim().removePrefix("$") }.filter { it.isNotEmpty() }
        if (parts.size != 2) return null
        val a = parts[0].toDoubleOrNull() ?: return null
        val b = parts[1].toDoubleOrNull() ?: return null
        return if (a >= 0 && b >= 0) a to b else null
    }

    /** USD cost of one request. */
    fun cost(p: Pair<Double, Double>, tin: Int, tout: Int): Double = (tin * p.first + tout * p.second) / 1_000_000.0

    const val AED = 3.6725 // fixed peg to the US dollar

    /** "$0.00031" style. Shows enough digits for tiny amounts. */
    fun money(usd: Double, aed: Boolean): String {
        val v = if (aed) usd * AED else usd
        val sym = if (aed) "AED " else "$"
        val digits = when { v == 0.0 -> 2; v < 0.0001 -> 6; v < 0.01 -> 5; v < 1 -> 3; else -> 2 }
        return sym + String.format(Locale.US, "%.${digits}f", v)
    }
}
