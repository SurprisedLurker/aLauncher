package com.github.codeworkscreativehub.mlauncher

import com.github.codeworkscreativehub.mlauncher.data.HomeWidgetEntity
import com.github.codeworkscreativehub.mlauncher.ui.homewidgets.WidgetPages
import com.github.codeworkscreativehub.mlauncher.ui.homewidgets.WidgetPlacement
import org.junit.Assert.assertEquals
import org.junit.Test

class WidgetPagesTest {

    /** Two pages: widget 1, then a stack of 2 and 3; and widget 4. */
    private val saved = WidgetPages.flatten(
        listOf(listOf(listOf(widget(1)), listOf(widget(2), widget(3))), listOf(listOf(widget(4))))
    )

    private fun widget(id: Int) = HomeWidgetEntity(id, 0, 3, 100)

    private fun ids(widgets: List<HomeWidgetEntity>) =
        WidgetPages.group(widgets).map { page -> page.map { spot -> spot.map { it.appWidgetId } } }

    private fun List<HomeWidgetEntity>.columnsOf(id: Int) = first { it.appWidgetId == id }.columns

    @Test
    fun widgetsSavedBeforePagesStayInOrderOnOnePage() {
        val old = listOf(HomeWidgetEntity(9, 0, 3, 100), HomeWidgetEntity(5, 1, 3, 100), HomeWidgetEntity(7, 4, 3, 100))
        assertEquals(listOf(listOf(listOf(9), listOf(5), listOf(7))), ids(old))
    }

    @Test
    fun groupingUndoesFlattening() {
        assertEquals(listOf(listOf(listOf(1), listOf(2, 3)), listOf(listOf(4))), ids(saved))
        assertEquals(saved, WidgetPages.flatten(WidgetPages.group(saved.shuffled())))
    }

    @Test
    fun emptyPagesAndGapsDisappear() {
        assertEquals(listOf(listOf(listOf(4))), ids(saved.filter { it.appWidgetId == 4 }))
        assertEquals(0, WidgetPages.flatten(WidgetPages.group(saved.filter { it.appWidgetId == 4 })).single().page)
        assertEquals(emptyList<HomeWidgetEntity>(), WidgetPages.flatten(listOf(listOf(emptyList()), emptyList())))
    }

    @Test
    fun newWidgetsGoWhereAsked() {
        fun add(placement: WidgetPlacement, anchor: Int?) = ids(WidgetPages.add(saved, 8, placement, anchor))
        assertEquals(listOf(listOf(listOf(1), listOf(2, 3), listOf(8)), listOf(listOf(4))), add(WidgetPlacement.SAME_PAGE, 1))
        assertEquals(listOf(listOf(listOf(1), listOf(2, 3)), listOf(listOf(4), listOf(8))), add(WidgetPlacement.SAME_PAGE, 4))
        assertEquals(listOf(listOf(listOf(1), listOf(2, 3, 8)), listOf(listOf(4))), add(WidgetPlacement.SAME_STACK, 2))
        assertEquals(listOf(listOf(listOf(1), listOf(2, 3)), listOf(listOf(4)), listOf(listOf(8))), add(WidgetPlacement.NEW_PAGE, 1))
        // The anchor was removed meanwhile, or there is none
        assertEquals(add(WidgetPlacement.SAME_PAGE, 1), add(WidgetPlacement.SAME_STACK, 99))
        assertEquals(add(WidgetPlacement.SAME_PAGE, 1), add(WidgetPlacement.SAME_PAGE, null))
        assertEquals(listOf(listOf(listOf(8))), ids(WidgetPages.add(emptyList(), 8, WidgetPlacement.SAME_STACK, 1)))
    }

    @Test
    fun stackingMovesOneWidgetAndKeepsTheTargetsSize() {
        val stacked = WidgetPages.stackOnto(saved, 4, 1)
        assertEquals(listOf(listOf(listOf(1, 4), listOf(2, 3))), ids(stacked))
        assertEquals(3, stacked.columnsOf(1))
        assertEquals(0, stacked.columnsOf(4))
        assertEquals(listOf(listOf(listOf(1), listOf(3)), listOf(listOf(4, 2))), ids(WidgetPages.stackOnto(saved, 2, 4)))
        assertEquals(saved, WidgetPages.stackOnto(saved, 2, 3))
        assertEquals(saved, WidgetPages.stackOnto(saved, 2, 99))
    }

    @Test
    fun takingOutOfAStackPutsTheWidgetAfterIt() {
        val unstacked = WidgetPages.unstack(saved, 2)
        assertEquals(listOf(listOf(listOf(1), listOf(3), listOf(2)), listOf(listOf(4))), ids(unstacked))
        assertEquals(0, unstacked.columnsOf(2))
        assertEquals(saved, WidgetPages.unstack(saved, 1))
    }

    @Test
    fun movingInAStackStopsAtItsEnds() {
        assertEquals(listOf(3, 2), ids(WidgetPages.moveInStack(saved, 3, -1))[0][1])
        assertEquals(saved, WidgetPages.moveInStack(saved, 3, 1))
    }

    @Test
    fun movingToAPageTakesTheWholeStack() {
        assertEquals(listOf(listOf(listOf(1)), listOf(listOf(4), listOf(2, 3))), ids(WidgetPages.moveToPage(saved, 3, 1)))
        assertEquals(listOf(listOf(listOf(1)), listOf(listOf(4)), listOf(listOf(2, 3))), ids(WidgetPages.moveToPage(saved, 3, 2)))
        assertEquals(listOf(listOf(listOf(1), listOf(2, 3), listOf(4))), ids(WidgetPages.moveToPage(saved, 4, 0)))
        assertEquals(saved, WidgetPages.moveToPage(saved, 4, 1))
        assertEquals(saved, WidgetPages.moveToPage(saved, 4, 5))
    }

    @Test
    fun swipesSettleOnTheNearestPageOrFollowAFling() {
        fun after(scroll: Int, velocity: Float, start: Int) = WidgetPages.pageAfterSwipe(scroll, 1000, velocity, 50, start, 2)
        assertEquals(0, after(400, 0f, 0))
        assertEquals(1, after(600, 0f, 0))
        assertEquals(1, after(100, -500f, 0))
        // Flinging back returns to where the swipe began
        assertEquals(0, after(600, 500f, 0))
        assertEquals(1, after(1400, 500f, 1))
        assertEquals(0, after(900, 500f, 1))
        assertEquals(2, after(2000, -500f, 2))
        assertEquals(0, after(0, 500f, 0))
        assertEquals(1, WidgetPages.pageAfterSwipe(0, 0, 0f, 50, 1, 2))
    }
}
