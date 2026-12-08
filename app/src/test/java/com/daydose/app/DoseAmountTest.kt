package com.daydose.app

import com.daydose.app.data.DoseAmount
import org.junit.Assert.assertEquals
import org.junit.Test
class DoseAmountTest {
    @Test fun units() {
        assertEquals(3, DoseAmount.units("2.5 films"))
        assertEquals(1, DoseAmount.units("1 tablet"))
        assertEquals(2, DoseAmount.units("1 1/2 tablets"))
        assertEquals(1, DoseAmount.units("1/2 tablet"))
        assertEquals(1, DoseAmount.units("0.5 mL"))
        assertEquals(null, DoseAmount.units("500 mg"))
        assertEquals(null, DoseAmount.units(""))
        assertEquals(2, DoseAmount.units("2 puffs"))
    }
}
