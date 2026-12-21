package com.regis.estoquecarro.core

object Units {
    val presets = listOf("kg", "g", "un", "L", "ml")
    private val decimalUnits = setOf("kg", "g", "l", "ml")

    fun isPreset(unit: String) = presets.any { it.equals(unit, ignoreCase = true) }
    fun isPresetDecimal(unit: String) = unit.lowercase() in decimalUnits

    private fun group(unit: String): String? = when (unit.lowercase()) {
        "kg", "g" -> "PESO"
        "l", "ml" -> "VOLUME"
        else -> null
    }

    /** Fator (numerador, denominador) para converter de [from] para [to]; null se incompatíveis. */
    fun conversion(from: String, to: String): Pair<Long, Long>? {
        val f = from.lowercase()
        val t = to.lowercase()
        if (f == t) return 1L to 1L
        val g = group(f) ?: return null
        if (g != group(t)) return null
        return if (f == "kg" || f == "l") 1000L to 1L else 1L to 1000L
    }

    /** Converte um valor (em milésimos). Retorna null se incompatível ou se perderia precisão. */
    fun convert(value: Long, from: String, to: String): Long? {
        val (n, d) = conversion(from, to) ?: return null
        val prod = try { Math.multiplyExact(value, n) } catch (e: ArithmeticException) { return null }
        return if (prod % d == 0L) prod / d else null
    }
}
