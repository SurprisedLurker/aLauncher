package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import com.github.codeworkscreativehub.mlauncher.ui.homewidgets.WidgetArrangement.Align
import kotlin.math.abs
import kotlin.math.roundToInt

/** Lays out the widgets in rows and, in edit mode, handles dragging to reorder and resizing. */
@SuppressLint("ViewConstructor")
class HomeWidgetsLayout(context: Context) : ViewGroup(context) {

    /** Widgets in display order. Reordering changes this list, not the children, so touches aren't interrupted. */
    val widgets = mutableListOf<HomeWidgetView>()

    var align = Align.LEFT
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    /** Tallest a widget may be made, so it stays within the widget area. */
    var maxWidgetHeight = Int.MAX_VALUE

    var editing = false
        set(value) {
            if (!value) finishTouch()
            field = value
            widgets.forEach { it.editing = value }
        }

    /** Order or sizes changed and should be saved. */
    var onChanged: () -> Unit = {}
    var onWidgetTapped: (HomeWidgetView) -> Unit = {}

    private val density = resources.displayMetrics.density
    private val gap = (8 * density).toInt()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var slots = emptyList<WidgetArrangement.Slot>()

    private enum class Touch { NONE, PRESS, DRAG, RESIZE }

    private var touch = Touch.NONE
    private var active: HomeWidgetView? = null
    private var resizeWidth = false
    private var resizeHeight = false
    private var downX = 0f
    private var downY = 0f
    private var fingerX = 0f
    private var fingerY = 0f
    private var grabX = 0f
    private var grabY = 0f
    private var startColumns = 0
    private var startHeight = 0

    fun setWidgets(newWidgets: List<HomeWidgetView>) {
        if (widgets == newWidgets) return
        finishTouch()
        widgets.filter { it !in newWidgets }.forEach { removeView(it) }
        newWidgets.filter { it.parent !== this }.forEach {
            // It may come from another page
            (it.parent as? ViewGroup)?.removeView(it)
            addView(it)
        }
        widgets.clear()
        widgets.addAll(newWidgets)
        widgets.forEach { it.editing = editing }
        requestLayout()
    }

    fun move(widget: HomeWidgetView, offset: Int) {
        val from = widgets.indexOf(widget)
        val to = from + offset
        if (from == -1 || to !in widgets.indices) return
        widgets.add(to, widgets.removeAt(from))
        requestLayout()
        onChanged()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        var sizedNew = false
        widgets.forEach {
            if (width > 0 && (it.needsSize)) {
                it.applySize(width, gap)
                sizedNew = true
            }
        }
        slots = WidgetArrangement.arrange(
            widgets.map { WidgetArrangement.Size(it.columns, it.heightPx) }, width, gap, align
        )
        widgets.forEachIndexed { index, widget ->
            widget.measure(
                MeasureSpec.makeMeasureSpec(slots[index].width, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(slots[index].height, MeasureSpec.EXACTLY)
            )
        }
        setMeasuredDimension(width, WidgetArrangement.totalHeight(slots))
        if (sizedNew) post { onChanged() }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        widgets.forEachIndexed { index, widget ->
            slots.getOrNull(index)?.let { widget.layout(it.x, it.y, it.x + it.width, it.y + it.height) }
        }
        if (touch == Touch.DRAG) followFinger()
    }

    // ---- Editing. Widgets don't receive touches while it is on. ----

    override fun onInterceptTouchEvent(ev: MotionEvent) = editing

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!editing) return false
        fingerX = event.x
        fingerY = event.y
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val widget = slots.indexOfFirst { it.contains(event.x, event.y) }.let { widgets.getOrNull(it) } ?: return false
                parent.requestDisallowInterceptTouchEvent(true)
                active = widget
                touch = Touch.PRESS
                downX = event.x
                downY = event.y
                grabX = event.x - widget.left
                grabY = event.y - widget.top
                startColumns = widget.columns
                startHeight = widget.heightPx
                // The edge areas that resize never take more than a third, so there is always room to drag
                val edge = HANDLE_TOUCH_DP * density
                resizeWidth = widget.canResizeWidth && grabX > widget.width - minOf(edge, widget.width / 3f)
                resizeHeight = widget.canResizeHeight && grabY > widget.height - minOf(edge, widget.height / 3f)
            }

            MotionEvent.ACTION_MOVE -> {
                if (touch == Touch.PRESS && (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop)) {
                    if (resizeWidth || resizeHeight) {
                        touch = Touch.RESIZE
                        active?.resizing = true
                    } else {
                        touch = Touch.DRAG
                        active?.translationZ = 8 * density
                    }
                }
                when (touch) {
                    Touch.RESIZE -> resize()
                    Touch.DRAG -> drag()
                    else -> {}
                }
            }

            MotionEvent.ACTION_UP -> {
                val tapped = active.takeIf { touch == Touch.PRESS }
                finishTouch()
                tapped?.let(onWidgetTapped)
            }

            MotionEvent.ACTION_CANCEL -> finishTouch()
        }
        return true
    }

    private fun resize() {
        val widget = active ?: return
        if (resizeWidth) {
            val step = WidgetArrangement.columnWidth(width, gap) + gap
            widget.columns = (startColumns + ((fingerX - downX) / step).roundToInt())
                .coerceIn(widget.columnLimits(width, gap))
        }
        if (resizeHeight) {
            widget.heightPx = (startHeight + (fingerY - downY).toInt()).coerceIn(widget.heightLimits(maxWidgetHeight))
        }
        requestLayout()
    }

    private fun drag() {
        val widget = active ?: return
        val index = widgets.indexOf(widget)
        val target = WidgetArrangement.dropIndex(slots, index, fingerX, fingerY)
        if (target != index) {
            widgets.add(target, widgets.removeAt(index))
            requestLayout()
        }
        followFinger()
        scrollWhenNearEdge()
    }

    private fun followFinger() {
        val widget = active ?: return
        widget.translationX = fingerX - grabX - widget.left
        widget.translationY = fingerY - grabY - widget.top
    }

    /** Lets a widget be dragged past the visible part when the widgets overflow. */
    private fun scrollWhenNearEdge() {
        val scroller = parent?.parent as? View ?: return // The pager is in between
        val edge = (EDGE_SCROLL_DP * density).toInt()
        val visibleY = fingerY - scroller.scrollY
        val step = (6 * density).toInt()
        if (visibleY < edge) scroller.scrollBy(0, -step)
        else if (visibleY > scroller.height - edge) scroller.scrollBy(0, step)
    }

    private fun finishTouch() {
        val widget = active
        val changed = touch == Touch.DRAG || touch == Touch.RESIZE
        val wasResizing = touch == Touch.RESIZE
        touch = Touch.NONE
        active = null
        if (widget == null) return
        widget.translationZ = 0f
        widget.animate().translationX(0f).translationY(0f).setDuration(120).start()
        if (wasResizing) widget.post { widget.resizing = false }
        if (changed) onChanged()
    }

    private companion object {
        const val HANDLE_TOUCH_DP = 28
        const val EDGE_SCROLL_DP = 32
    }
}
