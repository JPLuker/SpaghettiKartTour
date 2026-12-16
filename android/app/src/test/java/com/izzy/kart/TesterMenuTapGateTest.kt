package com.izzy.kart

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TesterMenuTapGateTest {
    @Test fun opensOnlyOnTheTenthTapAndResets() {
        val gate = TesterMenuTapGate()
        repeat(2) {
            repeat(9) { assertFalse(gate.tap()) }
            assertTrue(gate.tap())
        }
        assertFalse(TesterMenuTapGate().tap())
    }
}
