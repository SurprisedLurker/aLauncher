package com.github.codeworkscreativehub.mlauncher

import com.github.codeworkscreativehub.mlauncher.helper.yearPercent
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.GregorianCalendar

class YearPercentTest {
    private fun percents(year: Int, month: Int, day: Int) =
        (0..2).map { yearPercent(GregorianCalendar(year, month, day), it) }

    @Test
    fun countsTheCurrentDay() {
        assertEquals(listOf("0", "0.3", "0.27"), percents(2027, Calendar.JANUARY, 1))
        assertEquals(listOf("1", "0.5", "0.55"), percents(2027, Calendar.JANUARY, 2))
        assertEquals(listOf("50", "50.1", "50.14"), percents(2027, Calendar.JULY, 2))
    }

    @Test
    fun onlyTheLastDayIsAHundred() {
        assertEquals(listOf("99", "99.7", "99.73"), percents(2027, Calendar.DECEMBER, 30))
        assertEquals(listOf("100", "100.0", "100.00"), percents(2027, Calendar.DECEMBER, 31))
    }

    @Test
    fun countsTheExtraDayInLeapYears() {
        assertEquals(listOf("50", "50.0", "50.00"), percents(2028, Calendar.JULY, 1))
        assertEquals(listOf("99", "99.7", "99.73"), percents(2028, Calendar.DECEMBER, 30))
        assertEquals(listOf("100", "100.0", "100.00"), percents(2028, Calendar.DECEMBER, 31))
    }
}
