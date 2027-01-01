package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import com.github.codeworkscreativehub.mlauncher.data.HomeWidgetEntity
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** How the saved widgets form stacks: widgets that share a position are a stack. Free of Android types. */
object WidgetStacks {

    /** Spots of widgets, all in display order. */
    fun group(saved: List<HomeWidgetEntity>): List<List<HomeWidgetEntity>> = saved
        .sortedWith(compareBy({ it.position }, { it.stackIndex }, { it.appWidgetId }))
        .groupBy { it.position }.values.toList()

    /** The reverse of [group]. Numbers everything anew and leaves out empty spots. */
    fun flatten(spots: List<List<HomeWidgetEntity>>): List<HomeWidgetEntity> = spots
        .filter { it.isNotEmpty() }
        .flatMapIndexed { position, spot ->
            spot.mapIndexed { index, widget -> widget.copy(position = position, stackIndex = index) }
        }

    /** Adds a widget that isn't sized yet, to the stack that [stackOnId] is in or else in a spot of its own at the end. */
    fun add(saved: List<HomeWidgetEntity>, id: Int, stackOnId: Int?) = edit(saved) { spots ->
        val widget = HomeWidgetEntity(id, 0, 0, 0)
        spots.find { it.has(stackOnId) }?.add(widget) ?: spots.add(mutableListOf(widget))
    }

    /** Moves one widget to the end of the stack that [targetId] is in. The spot keeps its size if the widget fits. */
    fun stackOnto(saved: List<HomeWidgetEntity>, id: Int, targetId: Int) = edit(saved) { spots ->
        val from = spots.find { it.has(id) } ?: return@edit
        val to = spots.find { it.has(targetId) } ?: return@edit
        if (from !== to) to.add(from.take(id).unsized())
    }

    /** Gives a stacked widget its own spot after the stack, at its default size. */
    fun unstack(saved: List<HomeWidgetEntity>, id: Int) = edit(saved) { spots ->
        val index = spots.indexOfFirst { it.has(id) }
        if (index >= 0 && spots[index].size > 1) spots.add(index + 1, mutableListOf(spots[index].take(id).unsized()))
    }

    fun moveInStack(saved: List<HomeWidgetEntity>, id: Int, offset: Int) = edit(saved) { spots ->
        val spot = spots.find { it.has(id) } ?: return@edit
        val to = spot.indexOfFirst { it.appWidgetId == id } + offset
        if (to in spot.indices) spot.add(to, spot.take(id))
    }

    /** Widget to settle on when a swipe ends at [scroll], at most one from [start]. [velocity] is the finger's. */
    fun indexAfterSwipe(scroll: Int, width: Int, velocity: Float, minFling: Int, start: Int, last: Int): Int {
        if (width <= 0) return start
        val at = scroll.toFloat() / width
        val target = when {
            abs(velocity) < minFling -> at.roundToInt()
            velocity < 0 -> floor(at).toInt() + 1
            else -> ceil(at).toInt() - 1
        }
        return target.coerceIn(start - 1, start + 1).coerceIn(0, last.coerceAtLeast(0))
    }

    private fun edit(
        saved: List<HomeWidgetEntity>,
        change: (MutableList<MutableList<HomeWidgetEntity>>) -> Unit
    ): List<HomeWidgetEntity> {
        val spots = group(saved).map { it.toMutableList() }.toMutableList()
        change(spots)
        return flatten(spots)
    }

    private fun List<HomeWidgetEntity>.has(id: Int?) = any { it.appWidgetId == id }
    private fun MutableList<HomeWidgetEntity>.take(id: Int) = removeAt(indexOfFirst { it.appWidgetId == id })
    private fun HomeWidgetEntity.unsized() = copy(columns = 0, heightDp = 0)
}
