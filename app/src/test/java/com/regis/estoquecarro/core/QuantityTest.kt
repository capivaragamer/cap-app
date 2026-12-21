package com.regis.estoquecarro.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuantityTest {
    private fun ok(text: String, dec: Boolean = true): Long =
        (Quantity.parse(text, dec) as ParseResult.Ok).milli

    @Test fun parsesDecimalsWithCommaAndDot() {
        assertEquals(2500L, ok("2,500"))
        assertEquals(2500L, ok("2.5"))
        assertEquals(250L, ok("0,250"))
        assertEquals(500L, ok(",5"))
        assertEquals(1250L, ok("1,25"))
        assertEquals(3000L, ok("3"))
        assertEquals(2750L, ok("2,750"))
    }

    @Test fun integerProductsRejectDecimals() {
        assertTrue(Quantity.parse("2,5", false) is ParseResult.Error)
        assertEquals(3000L, ok("3", false))
    }

    @Test fun rejectsGarbage() {
        assertTrue(Quantity.parse("abc", true) is ParseResult.Error)
        assertTrue(Quantity.parse("1,2345", true) is ParseResult.Error)
        assertTrue(Quantity.parse("1,2,3", true) is ParseResult.Error)
        assertTrue(Quantity.parse("", true) is ParseResult.Empty)
        assertTrue(Quantity.parse("1234567890123", true) is ParseResult.Error)
    }

    @Test fun noFloatingPointDrift() {
        var sum = 0L
        repeat(10) { sum += ok("0,1") }
        assertEquals(1000L, sum)
        assertEquals("1", Quantity.format(sum))
    }

    @Test fun formats() {
        assertEquals("1,25", Quantity.format(1250))
        assertEquals("3", Quantity.format(3000))
        assertEquals("0,001", Quantity.format(1))
        assertEquals("-0,5", Quantity.format(-500))
        assertEquals("+2,5", Quantity.signed(2500))
        assertEquals("1,25 kg", Quantity.withUnit(1250, "kg"))
        assertEquals("3,75 kg · 3 un", Quantity.sumByUnit(listOf(2500L to "kg", 3000L to "un", 1250L to "kg")))
    }
}
