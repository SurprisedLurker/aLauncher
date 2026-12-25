package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import kotlin.math.ceil

/**
 * Places widgets left to right in rows of [COLUMNS] columns, starting a new row when the next one doesn't fit.
 * Widgets therefore never overlap or leave the screen, whatever their order and size. Free of Android types.
 */
object WidgetArrangement {

    const val COLUMNS = 6

    enum class Align { LEFT, CENTER, RIGHT }

    data class Size(val columns: Int, val height: Int)

    data class Slot(val x: Int, val y: Int, val width: Int, val height: Int) {
        fun contains(px: Float, py: Float) = px >= x && px < x + width && py >= y && py < y + height
    }

    fun columnWidth(totalWidth: Int, gap: Int): Int =
        ((totalWidth - gap * (COLUMNS - 1)) / COLUMNS).coerceAtLeast(1)

    fun widthOf(columns: Int, totalWidth: Int, gap: Int): Int =
        // Full width takes the rounding remainder too, so it lines up with the app list
        if (columns >= COLUMNS) totalWidth else columns * (columnWidth(totalWidth, gap) + gap) - gap

    /** Fewest columns that are at least [width] wide. */
    fun columnsFor(width: Int, totalWidth: Int, gap: Int): Int =
        ceil((width + gap).toDouble() / (columnWidth(totalWidth, gap) + gap)).toInt().coerceIn(1, COLUMNS)

    /** Most columns that are at most [width] wide. */
    fun columnsWithin(width: Int, totalWidth: Int, gap: Int): Int =
        ((width.toLong() + gap) / (columnWidth(totalWidth, gap) + gap)).coerceIn(1L, COLUMNS.toLong()).toInt()

    fun arrange(sizes: List<Size>, totalWidth: Int, gap: Int, align: Align): List<Slot> {
        val slots = ArrayList<Slot>(sizes.size)
        var y = 0
        var start = 0
        while (start < sizes.size) {
            var end = start
            var columns = 0
            while (end < sizes.size && (end == start || columns + sizes[end].columns <= COLUMNS)) {
                columns += sizes[end].columns
                end++
            }
            val row = sizes.subList(start, end)
            val rowWidth = row.sumOf { widthOf(it.columns, totalWidth, gap) } + gap * (row.size - 1)
            var x = when (align) {
                Align.LEFT -> 0
                Align.CENTER -> (totalWidth - rowWidth) / 2
                Align.RIGHT -> totalWidth - rowWidth
            }
            for (size in row) {
                val width = widthOf(size.columns, totalWidth, gap)
                slots += Slot(x, y, width, size.height)
                x += width + gap
            }
            y += row.maxOf { it.height } + gap
            start = end
        }
        return slots
    }

    fun totalHeight(slots: List<Slot>): Int = slots.maxOfOrNull { it.y + it.height } ?: 0

    /**
     * Index the widget at [dragged] should move to while the finger is at ([x], [y]). It only moves once the
     * finger is past the middle of another widget, so widgets of different sizes don't swap back and forth.
     */
    fun dropIndex(slots: List<Slot>, dragged: Int, x: Float, y: Float): Int {
        val over = slots.indexOfFirst { it.contains(x, y) }
        if (over == -1 || over == dragged) return dragged
        val target = slots[over]
        val pastMiddle = if (target.y == slots[dragged].y) {
            x - (target.x + target.width / 2f)
        } else {
            y - (target.y + target.height / 2f)
        }
        return if ((over > dragged && pastMiddle > 0) || (over < dragged && pastMiddle < 0)) over else dragged
    }
}
