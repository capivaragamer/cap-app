package com.regis.estoquecarro.core

import java.math.BigDecimal

/** Resultado da leitura de um campo de quantidade digitado pelo usuário. */
sealed class ParseResult {
    object Empty : ParseResult()
    data class Ok(val milli: Long) : ParseResult()
    data class Error(val message: String) : ParseResult()
}

/**
 * Todas as quantidades são guardadas como Long em "milésimos" da unidade do produto
 * (1,250 kg = 1250). Isso evita erros de ponto flutuante: toda a conta é feita com inteiros.
 */
object Quantity {
    const val SCALE = 1000L
    private val pattern = Regex("^(\\d+\\.?\\d{0,3}|\\.\\d{1,3})$")

    fun parse(text: String, allowDecimal: Boolean): ParseResult {
        val t = text.trim().replace(',', '.')
        if (t.isEmpty()) return ParseResult.Empty
        if (!pattern.matches(t)) {
            val frac = t.substringAfter('.', "")
            return if (t.count { it == '.' } == 1 && frac.length > 3 && frac.all { it.isDigit() })
                ParseResult.Error("Use no máximo 3 casas decimais")
            else ParseResult.Error("Valor inválido")
        }
        if (t.substringBefore('.').length > 12) return ParseResult.Error("Número grande demais")
        if (!allowDecimal && t.contains('.')) {
            return ParseResult.Error("Este produto aceita apenas números inteiros")
        }
        var n = t
        if (n.startsWith('.')) n = "0$n"
        if (n.endsWith('.')) n = n.dropLast(1)
        return try {
            ParseResult.Ok(BigDecimal(n).movePointRight(3).longValueExact())
        } catch (e: ArithmeticException) {
            ParseResult.Error("Valor inválido")
        }
    }

    /** 1250 -> "1,25"; 3000 -> "3"; -500 -> "-0,5". */
    fun format(milli: Long): String {
        val neg = milli < 0
        val a = if (neg) -milli else milli
        val whole = a / SCALE
        val frac = a % SCALE
        val s = if (frac == 0L) whole.toString()
        else "$whole," + frac.toString().padStart(3, '0').trimEnd('0')
        return if (neg) "-$s" else s
    }

    fun withUnit(milli: Long, unit: String): String = "${format(milli)} $unit"

    /** Com sinal explícito: +2,5 / -1. */
    fun signed(milli: Long): String = (if (milli > 0) "+" else "") + format(milli)

    /** Soma quantidades agrupando por unidade: "3,75 kg · 3 un". */
    fun sumByUnit(entries: List<Pair<Long, String>>): String {
        val totals = LinkedHashMap<String, Long>()
        for ((q, u) in entries) totals[u] = (totals[u] ?: 0L) + q
        return totals.entries.joinToString(" · ") { withUnit(it.value, it.key) }
    }
}
