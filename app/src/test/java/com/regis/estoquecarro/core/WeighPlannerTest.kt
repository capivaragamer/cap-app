package com.regis.estoquecarro.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WeighPlannerTest {
    private fun prod(stock: Long, unit: String = "kg", dec: Boolean = true) =
        mapOf(1L to ProductSnapshot(1, "Queijo", unit, dec, stock))

    @Test fun heavierWeightTakesOnlyTheExtra() {
        // estoque 20, pedido de 2 -> 18; pesou 2,180 -> 17,820
        val r = StockPlanner.planWeigh(prod(18_000), listOf(WeighEntry(1, 2_000, 2_180)))
        assertEquals(17_820L, r.single().after)
        assertEquals(-180L, r.single().delta)
    }

    @Test fun lighterWeightReturnsTheDifference() {
        val r = StockPlanner.planWeigh(prod(18_000), listOf(WeighEntry(1, 2_000, 1_850)))
        assertEquals(18_150L, r.single().after)
        assertEquals(150L, r.single().delta)
    }

    @Test fun equalWeightChangesNothing() {
        assertTrue(StockPlanner.planWeigh(prod(18_000), listOf(WeighEntry(1, 2_000, 2_000))).isEmpty())
    }

    @Test fun correctionsApplyOnlyTheNewDifference() {
        var stock = 18_000L // depois do pedido de 2 kg
        var applied = 2_000L
        for ((real, expectedStock) in listOf(2_180L to 17_820L, 2_200L to 17_800L, 2_150L to 17_850L)) {
            val ch = StockPlanner.planWeigh(prod(stock), listOf(WeighEntry(1, applied, real))).single()
            stock = ch.after; applied = real
            assertEquals(expectedStock, stock)
        }
        assertEquals(20_000L - 2_150L, stock) // estoque inicial - saída real final
    }

    @Test fun neverNegative() {
        val e = expectThrows<StockException.Insufficient> {
            StockPlanner.planWeigh(prod(100), listOf(WeighEntry(1, 2_000, 2_180)))
        }
        assertEquals("Queijo", e.productName)
    }

    @Test fun unitProductsRejectFractionsAndNegatives() {
        expectThrows<StockException.Invalid> { StockPlanner.planWeigh(prod(10_000, "un", false), listOf(WeighEntry(1, 3_000, 2_500))) }
        expectThrows<StockException.Invalid> { StockPlanner.planWeigh(prod(10_000), listOf(WeighEntry(1, 2_000, -1))) }
        assertEquals(11_000L, StockPlanner.planWeigh(prod(10_000, "un", false), listOf(WeighEntry(1, 3_000, 2_000))).single().after)
    }

    @Test fun emptyAndUnknown() {
        expectThrows<StockException.Empty> { StockPlanner.planWeigh(prod(1_000), emptyList()) }
        expectThrows<StockException.NotFound> { StockPlanner.planWeigh(prod(1_000), listOf(WeighEntry(9, 1_000, 1_000))) }
    }

    @Test fun weighStatusRules() {
        assertEquals(WeighStatus.PENDING, weighStatus(5, 0))
        assertEquals(WeighStatus.PARTIAL, weighStatus(5, 2))
        assertEquals(WeighStatus.DONE, weighStatus(5, 5))
    }
}
