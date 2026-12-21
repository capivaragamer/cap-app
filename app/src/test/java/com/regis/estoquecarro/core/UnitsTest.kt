package com.regis.estoquecarro.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UnitsTest {
    @Test fun convertsCompatibleUnits() {
        assertEquals(1_500_000L, Units.convert(1500, "kg", "g"))
        assertEquals(1500L, Units.convert(1_500_000, "g", "kg"))
        assertEquals(2_000_000L, Units.convert(2000, "L", "ml"))
        assertEquals(5000L, Units.convert(5000, "kg", "kg"))
    }

    @Test fun refusesIncompatibleOrLossy() {
        assertNull(Units.convert(1000, "kg", "L"))
        assertNull(Units.convert(1000, "un", "kg"))
        assertNull(Units.convert(1, "g", "kg"))
    }
}
