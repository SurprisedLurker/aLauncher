package com.github.codeworkscreativehub.mlauncher

import com.github.codeworkscreativehub.mlauncher.helper.yearPercent
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.GregorianCalendar

class YearPercentTest {
    private fun percent(year: Int, month: Int, day: Int) = yearPercent(GregorianCalendar(year, month, day))

    @Test
    fun goesFromZeroToNinetyNine() {
        assertEquals(0, percent(2027, Calendar.JANUARY, 1))
        assertEquals(49, percent(2027, Calendar.JULY, 2))
        assertEquals(50, percent(2027, Calendar.JULY, 3))
        assertEquals(99, percent(2027, Calendar.DECEMBER, 31))
    }

    @Test
    fun countsTheExtraDayInLeapYears() {
        assertEquals(49, percent(2028, Calendar.JULY, 1))
        assertEquals(50, percent(2028, Calendar.JULY, 2))
        assertEquals(99, percent(2028, Calendar.DECEMBER, 31))
    }
}
