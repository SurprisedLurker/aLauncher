package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import com.github.codeworkscreativehub.mlauncher.data.HomeWidgetEntity
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** Where a new widget goes, relative to the widget whose menu it was added from. */
enum class WidgetPlacement { SAME_PAGE, SAME_STACK, NEW_PAGE }

/**
 * How the saved widgets form pages and stacks. A page holds spots, and widgets that share a spot are a stack.
 * Pages and stacks exist only through their widgets, so an empty one disappears. Free of Android types.
 */
object WidgetPages {

    /** Pages of spots of widgets, all in display order. */
    fun group(saved: List<HomeWidgetEntity>): List<List<List<HomeWidgetEntity>>> = saved
        .sortedWith(compareBy({ it.page }, { it.position }, { it.stackIndex }, { it.appWidgetId }))
        .groupBy { it.page }.values
        .map { page -> page.groupBy { it.position }.values.toList() }

    /** The reverse of [group]. Numbers everything anew and leaves out what is empty. */
    fun flatten(pages: List<List<List<HomeWidgetEntity>>>): List<HomeWidgetEntity> {
        var position = 0
        return pages.map { page -> page.filter { it.isNotEmpty() } }.filter { it.isNotEmpty() }
            .flatMapIndexed { pageIndex, page ->
                page.flatMap { spot ->
                    val spotPosition = position++
                    spot.mapIndexed { index, widget ->
                        widget.copy(page = pageIndex, position = spotPosition, stackIndex = index)
                    }
                }
            }
    }

    /** Adds a widget that isn't sized yet. Without a known [anchorId] it goes to the end of the first page. */
    fun add(saved: List<HomeWidgetEntity>, id: Int, placement: WidgetPlacement, anchorId: Int?) = edit(saved) { pages ->
        val widget = HomeWidgetEntity(id, 0, 0, 0)
        val page = pages.find { page -> page.any { it.has(anchorId) } }
        val spot = page?.find { it.has(anchorId) }
        when {
            placement == WidgetPlacement.SAME_STACK && spot != null -> spot.add(widget)
            placement == WidgetPlacement.NEW_PAGE || pages.isEmpty() -> pages.add(mutableListOf(mutableListOf(widget)))
            else -> (page ?: pages.first()).add(mutableListOf(widget))
        }
    }

    /** Moves one widget to the end of the stack that [targetId] is in. The spot keeps its size if the widget fits. */
    fun stackOnto(saved: List<HomeWidgetEntity>, id: Int, targetId: Int) = edit(saved) { pages ->
        val from = pages.flatten().find { it.has(id) } ?: return@edit
        val to = pages.flatten().find { it.has(targetId) } ?: return@edit
        if (from === to) return@edit
        to.add(from.take(id).unsized())
    }

    /** Gives a stacked widget its own spot after the stack, at its default size. */
    fun unstack(saved: List<HomeWidgetEntity>, id: Int) = edit(saved) { pages ->
        val page = pages.find { page -> page.any { it.has(id) } } ?: return@edit
        val index = page.indexOfFirst { it.has(id) }
        if (page[index].size > 1) page.add(index + 1, mutableListOf(page[index].take(id).unsized()))
    }

    fun moveInStack(saved: List<HomeWidgetEntity>, id: Int, offset: Int) = edit(saved) { pages ->
        val spot = pages.flatten().find { it.has(id) } ?: return@edit
        val to = spot.indexOfFirst { it.appWidgetId == id } + offset
        if (to in spot.indices) spot.add(to, spot.take(id))
    }

    /** Moves the spot that [id] is in, with its whole stack. One past the last page makes a new page. */
    fun moveToPage(saved: List<HomeWidgetEntity>, id: Int, pageIndex: Int) = edit(saved) { pages ->
        val from = pages.find { page -> page.any { it.has(id) } } ?: return@edit
        if (pageIndex !in 0..pages.size || pages.getOrNull(pageIndex) === from) return@edit
        val spot = from.removeAt(from.indexOfFirst { it.has(id) })
        if (pageIndex == pages.size) pages.add(mutableListOf(spot)) else pages[pageIndex].add(spot)
    }

    /** Page to settle on when a swipe ends at [scroll], at most one away from [start]. [velocity] is the finger's. */
    fun pageAfterSwipe(scroll: Int, width: Int, velocity: Float, minFling: Int, start: Int, last: Int): Int {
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
        change: (MutableList<MutableList<MutableList<HomeWidgetEntity>>>) -> Unit
    ): List<HomeWidgetEntity> {
        val pages = group(saved).map { page -> page.map { it.toMutableList() }.toMutableList() }.toMutableList()
        change(pages)
        return flatten(pages)
    }

    private fun List<HomeWidgetEntity>.has(id: Int?) = any { it.appWidgetId == id }
    private fun MutableList<HomeWidgetEntity>.take(id: Int) = removeAt(indexOfFirst { it.appWidgetId == id })
    private fun HomeWidgetEntity.unsized() = copy(columns = 0, heightDp = 0)
}
