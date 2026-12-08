package com.daydose.app.data

object DoseAmount {
    /**
     * Whole units to count down from the refill supply for each dose. A part dose such as 2.5 films
     * counts as 3, so the refill warning comes early rather than late.
     */
    fun units(dose: String): Int? {
        val t = dose.trim()
        // A weight ("500 mg") isn't a count of pieces in the bottle.
        if (Regex("""\d\s*(mg|mcg|µg|g|grams?)\b""", RegexOption.IGNORE_CASE).containsMatchIn(t)) return null
        Regex("""^(\d+)\s+1/2\b""").find(t)?.let { return it.groupValues[1].toInt() + 1 }
        if (Regex("""^(1/2|½)""").containsMatchIn(t)) return 1
        val n = Regex("""^(\d+(?:\.\d+)?)""").find(t)?.groupValues?.get(1)?.toDoubleOrNull() ?: return null
        return kotlin.math.ceil(n).toInt().coerceAtLeast(1)
    }
}
