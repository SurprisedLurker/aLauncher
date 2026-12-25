package com.github.codeworkscreativehub.mlauncher

import com.github.codeworkscreativehub.mlauncher.ui.homewidgets.WidgetArrangement
import com.github.codeworkscreativehub.mlauncher.ui.homewidgets.WidgetArrangement.Align
import com.github.codeworkscreativehub.mlauncher.ui.homewidgets.WidgetArrangement.Size
import com.github.codeworkscreativehub.mlauncher.ui.homewidgets.WidgetArrangement.Slot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class WidgetArrangementTest {

    private val width = 1000
    private val gap = 20

    private fun arrange(vararg sizes: Size, align: Align = Align.LEFT) =
        WidgetArrangement.arrange(sizes.toList(), width, gap, align)

    @Test
    fun noWidgetsTakeNoSpace() {
        assertEquals(0, WidgetArrangement.totalHeight(arrange()))
    }

    @Test
    fun widgetsShareARowUntilItIsFull() {
        val slots = arrange(Size(3, 100), Size(3, 200), Size(1, 50))
        assertEquals(slots[0].y, slots[1].y)
        assertEquals(200 + gap, slots[2].y)
        assertEquals(270, WidgetArrangement.totalHeight(slots))
    }

    @Test
    fun widgetsNeverOverlapOrLeaveTheArea() {
        val random = Random(1)
        repeat(500) {
            val sizes = List(random.nextInt(1, 12)) { Size(random.nextInt(1, 7), random.nextInt(40, 600)) }
            val totalWidth = random.nextInt(200, 3000)
            val slots = WidgetArrangement.arrange(sizes, totalWidth, gap, Align.entries.random(random))
            slots.forEachIndexed { i, a ->
                assertTrue(a.x >= 0 && a.x + a.width <= totalWidth)
                slots.drop(i + 1).forEach { b ->
                    assertTrue(a.x + a.width <= b.x || b.x + b.width <= a.x || a.y + a.height <= b.y || b.y + b.height <= a.y)
                }
            }
        }
    }

    @Test
    fun rowsFollowTheAlignment() {
        val size = Size(2, 100)
        assertEquals(0, arrange(size, align = Align.LEFT)[0].x)
        arrange(size, align = Align.RIGHT)[0].let { assertEquals(width, it.x + it.width) }
        arrange(size, align = Align.CENTER)[0].let { assertEquals(width / 2, it.x + it.width / 2) }
    }

    @Test
    fun columnsCoverTheRequestedWidth() {
        for (columns in 1..WidgetArrangement.COLUMNS) {
            val exact = WidgetArrangement.widthOf(columns, width, gap)
            assertEquals(columns, WidgetArrangement.columnsFor(exact.coerceAtMost(980), width, gap))
        }
        assertEquals(1, WidgetArrangement.columnsFor(0, width, gap))
        assertEquals(WidgetArrangement.COLUMNS, WidgetArrangement.columnsFor(5000, width, gap))
        assertEquals(1, WidgetArrangement.columnsWithin(1, width, gap))
        assertEquals(WidgetArrangement.COLUMNS, WidgetArrangement.columnsWithin(Int.MAX_VALUE, width, gap))
    }

    @Test
    fun draggingMovesOnlyPastTheMiddleOfAnotherWidget() {
        val slots = listOf(Slot(0, 0, 100, 100), Slot(120, 0, 100, 100), Slot(0, 120, 220, 100))
        assertEquals(0, WidgetArrangement.dropIndex(slots, 0, 150f, 50f))
        assertEquals(1, WidgetArrangement.dropIndex(slots, 0, 190f, 50f))
        assertEquals(0, WidgetArrangement.dropIndex(slots, 0, 50f, 130f))
        assertEquals(2, WidgetArrangement.dropIndex(slots, 0, 50f, 200f))
        assertEquals(0, WidgetArrangement.dropIndex(slots, 2, 50f, 20f))
        assertEquals(2, WidgetArrangement.dropIndex(slots, 2, 110f, 50f))
    }
}
