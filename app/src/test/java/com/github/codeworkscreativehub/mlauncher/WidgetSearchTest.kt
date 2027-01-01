package com.github.codeworkscreativehub.mlauncher

import com.github.codeworkscreativehub.mlauncher.ui.homewidgets.WidgetSearch
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetSearchTest {

    private val widgets = listOf("Month view", "Schedule", "Météo")

    private fun search(query: String) =
        WidgetSearch.matches(WidgetSearch.normalize(query), WidgetSearch.normalize("Google Calendar"), widgets, WidgetSearch::normalize)

    @Test
    fun blankQueryShowsEverything() {
        assertEquals(widgets, search(""))
        assertEquals(widgets, search("  "))
    }

    @Test
    fun appNameMatchShowsAllItsWidgets() {
        assertEquals(widgets, search("calen"))
    }

    @Test
    fun widgetNameMatchShowsOnlyThatWidget() {
        assertEquals(listOf("Schedule"), search("sched"))
    }

    @Test
    fun caseSpacesAndAccentsAreIgnored() {
        assertEquals(listOf("Month view"), search("MONTHVIEW "))
        assertEquals(listOf("Météo"), search("meteo"))
    }

    @Test
    fun noMatchShowsNothing() {
        assertEquals(emptyList<String>(), search("battery"))
    }
}
