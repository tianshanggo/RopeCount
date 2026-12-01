package com.example.ropecount.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class CalorieCalculatorTest {

    @Test
    fun `met increases with speed`() {
        assertEquals(9.0, CalorieCalculator.met(60), 0.001)
        assertEquals(11.8, CalorieCalculator.met(100), 0.001)
        assertEquals(14.0, CalorieCalculator.met(140), 0.001)
    }

    @Test
    fun `ten minutes at 100 rpm for 60kg`() {
        val expected = 11.8 * 3.5 * 60.0 / 200.0 * 10.0
        val actual = CalorieCalculator.increment(60.0, 100, 600_000L)
        assertEquals(expected, actual, 0.001)
    }

    @Test
    fun `weight is clamped to realistic range`() {
        val low = CalorieCalculator.perMinute(10.0, 100)
        val min = CalorieCalculator.perMinute(25.0, 100)
        assertEquals(min, low, 0.001)
    }
}
