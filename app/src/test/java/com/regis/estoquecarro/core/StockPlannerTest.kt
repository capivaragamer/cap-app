package com.regis.estoquecarro.core

import org.junit.Assert.assertEquals
import org.junit.Test

class StockPlannerTest {
    private val a = ProductSnapshot(1, "Arroz", "kg", true, 15_000)
    private val b = ProductSnapshot(2, "Ovos", "un", false, 20_000)
    private val c = ProductSnapshot(3, "Feijão", "kg", true, 8_000)
    private val all = listOf(a, b, c).associateBy { it.id }

    @Test fun saleDeductsMultipleProducts() {
        val r = StockPlanner.planSale(all, linkedMapOf(1L to 2_500L, 2L to 3_000L, 3L to 1_250L))
        assertEquals(listOf(12_500L, 17_000L, 6_750L), r.map { it.after })
        assertEquals(listOf(-2_500L, -3_000L, -1_250L), r.map { it.delta })
    }

    @Test fun saleCanTakeExactlyAllStock() {
        assertEquals(0L, StockPlanner.planSale(all, mapOf(1L to 15_000L)).single().after)
    }

    @Test fun saleAboveStockIsRejectedAndNamesProduct() {
        val e = expectThrows<StockException.Insufficient> {
            StockPlanner.planSale(all, linkedMapOf(2L to 1_000L, 3L to 8_001L))
        }
        assertEquals("Feijão", e.productName)
    }

    @Test fun neverNegative() {
        expectThrows<StockException.Insufficient> { StockPlanner.planSale(all, mapOf(1L to 15_001L)) }
        expectThrows<StockException.Invalid> { StockPlanner.planSale(all, mapOf(1L to -1L)) }
    }

    @Test fun integerProductRejectsFraction() {
        expectThrows<StockException.Invalid> { StockPlanner.planSale(all, mapOf(2L to 1_500L)) }
        expectThrows<StockException.Invalid> { StockPlanner.planRestock(all, mapOf(2L to 500L)) }
    }

    @Test fun emptyOrderRejected() {
        expectThrows<StockException.Empty> { StockPlanner.planSale(all, mapOf(1L to 0L)) }
        expectThrows<StockException.Empty> { StockPlanner.planSale(all, emptyMap()) }
    }

    @Test fun unknownProductRejected() {
        expectThrows<StockException.NotFound> { StockPlanner.planSale(all, mapOf(99L to 1_000L)) }
    }

    @Test fun restockAlwaysAdds() {
        val r = StockPlanner.planRestock(mapOf(1L to a.copy(stockMilli = 5_000)), mapOf(1L to 10_000L))
        assertEquals(15_000L, r.single().after)
    }

    @Test fun refundReturnsExactly() {
        val after = StockPlanner.planSale(all, mapOf(1L to 2_500L)).single().after
        val r = StockPlanner.planRefund(mapOf(1L to a.copy(stockMilli = after)), mapOf(1L to 2_500L))
        assertEquals(15_000L, r.single().after)
    }

    @Test fun loadModes() {
        val items = linkedMapOf(1L to 4_000L)
        assertEquals(19_000L, StockPlanner.planLoad(all, items, LoadMode.ADD).single().after)
        assertEquals(4_000L, StockPlanner.planLoad(all, items, LoadMode.ADJUST).single().after)
        val rep = StockPlanner.planLoad(all, items, LoadMode.REPLACE)
        assertEquals(mapOf(1L to 4_000L, 2L to 0L, 3L to 0L), rep.associate { it.productId to it.after })
    }

    @Test fun loadRefusesDangerousOrEmpty() {
        expectThrows<StockException.Empty> { StockPlanner.planLoad(all, emptyMap(), LoadMode.REPLACE) }
        expectThrows<StockException.Empty> { StockPlanner.planLoad(all, mapOf(1L to 0L), LoadMode.ADD) }
        expectThrows<StockException.Empty> { StockPlanner.planLoad(all, mapOf(1L to 15_000L), LoadMode.ADJUST) }
    }

    @Test fun manualAdjust() {
        val ch = StockPlanner.planAdjust(a, 12_000)
        assertEquals(-3_000L, ch.delta)
        expectThrows<StockException.Invalid> { StockPlanner.planAdjust(a, 15_000) }
        expectThrows<StockException.Invalid> { StockPlanner.planAdjust(a, -1) }
    }

    @Test fun stockLevels() {
        assertEquals(StockLevel.OUT, stockLevel(0, 5_000))
        assertEquals(StockLevel.LOW, stockLevel(5_000, 5_000))
        assertEquals(StockLevel.OK, stockLevel(5_001, 5_000))
        assertEquals(StockLevel.OK, stockLevel(100, 0))
    }
}
