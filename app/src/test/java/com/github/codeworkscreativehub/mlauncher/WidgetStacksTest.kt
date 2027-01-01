package com.github.codeworkscreativehub.mlauncher

import com.github.codeworkscreativehub.mlauncher.data.HomeWidgetEntity
import com.github.codeworkscreativehub.mlauncher.ui.homewidgets.WidgetStacks
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetStacksTest {

    /** Widget 1, a stack of 2 and 3, and widget 4. */
    private val saved = WidgetStacks.flatten(listOf(listOf(widget(1)), listOf(widget(2), widget(3)), listOf(widget(4))))

    private fun widget(id: Int) = HomeWidgetEntity(id, 0, 3, 100)

    private fun ids(widgets: List<HomeWidgetEntity>) = WidgetStacks.group(widgets).map { spot -> spot.map { it.appWidgetId } }

    private fun List<HomeWidgetEntity>.columnsOf(id: Int) = first { it.appWidgetId == id }.columns

    @Test
    fun widgetsSavedBeforeStacksStayInOrder() {
        val old = listOf(HomeWidgetEntity(9, 0, 3, 100), HomeWidgetEntity(5, 1, 3, 100), HomeWidgetEntity(7, 4, 3, 100))
        assertEquals(listOf(listOf(9), listOf(5), listOf(7)), ids(old))
    }

    @Test
    fun groupingUndoesFlattening() {
        assertEquals(listOf(listOf(1), listOf(2, 3), listOf(4)), ids(saved))
        assertEquals(saved, WidgetStacks.flatten(WidgetStacks.group(saved.shuffled())))
    }

    @Test
    fun emptySpotsAndGapsDisappear() {
        val rest = WidgetStacks.flatten(WidgetStacks.group(saved.filter { it.appWidgetId == 4 }))
        assertEquals(0, rest.single().position)
        assertEquals(emptyList<HomeWidgetEntity>(), WidgetStacks.flatten(listOf(emptyList())))
    }

    @Test
    fun newWidgetsGoOnTheStackOrToTheEnd() {
        assertEquals(listOf(listOf(1), listOf(2, 3, 8), listOf(4)), ids(WidgetStacks.add(saved, 8, 2)))
        val atEnd = listOf(listOf(1), listOf(2, 3), listOf(4), listOf(8))
        assertEquals(atEnd, ids(WidgetStacks.add(saved, 8, null)))
        // The widget to stack on was removed meanwhile
        assertEquals(atEnd, ids(WidgetStacks.add(saved, 8, 99)))
        assertEquals(listOf(listOf(8)), ids(WidgetStacks.add(emptyList(), 8, 1)))
    }

    @Test
    fun stackingMovesOneWidgetAndKeepsTheTargetsSize() {
        val stacked = WidgetStacks.stackOnto(saved, 4, 1)
        assertEquals(listOf(listOf(1, 4), listOf(2, 3)), ids(stacked))
        assertEquals(3, stacked.columnsOf(1))
        assertEquals(0, stacked.columnsOf(4))
        assertEquals(listOf(listOf(1), listOf(3), listOf(4, 2)), ids(WidgetStacks.stackOnto(saved, 2, 4)))
        assertEquals(saved, WidgetStacks.stackOnto(saved, 2, 3))
        assertEquals(saved, WidgetStacks.stackOnto(saved, 2, 99))
    }

    @Test
    fun takingOutOfAStackPutsTheWidgetAfterIt() {
        val unstacked = WidgetStacks.unstack(saved, 2)
        assertEquals(listOf(listOf(1), listOf(3), listOf(2), listOf(4)), ids(unstacked))
        assertEquals(0, unstacked.columnsOf(2))
        assertEquals(saved, WidgetStacks.unstack(saved, 1))
        assertEquals(saved, WidgetStacks.unstack(saved, 99))
    }

    @Test
    fun movingInAStackStopsAtItsEnds() {
        assertEquals(listOf(3, 2), ids(WidgetStacks.moveInStack(saved, 3, -1))[1])
        assertEquals(saved, WidgetStacks.moveInStack(saved, 3, 1))
    }

    @Test
    fun swipesSettleOnTheNearestWidgetOrFollowAFling() {
        fun after(scroll: Int, velocity: Float, start: Int) = WidgetStacks.indexAfterSwipe(scroll, 1000, velocity, 50, start, 2)
        assertEquals(0, after(400, 0f, 0))
        assertEquals(1, after(600, 0f, 0))
        assertEquals(1, after(100, -500f, 0))
        // Flinging back returns to where the swipe began
        assertEquals(0, after(600, 500f, 0))
        assertEquals(1, after(1400, 500f, 1))
        assertEquals(0, after(900, 500f, 1))
        assertEquals(2, after(2000, -500f, 2))
        assertEquals(0, after(0, 500f, 0))
        assertEquals(1, WidgetStacks.indexAfterSwipe(0, 0, 0f, 50, 1, 2))
    }
}
