package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.ScrollView
import kotlin.math.abs

/**
 * Holds the pages of widgets and scrolls them only when they don't fit. Swipes that neither the widget nor this view
 * can use are passed to [gestureTarget], so the launcher's gestures also work on top of widgets.
 */
@SuppressLint("ViewConstructor")
class HomeWidgetsScrollView(context: Context, dotColor: Int) : ScrollView(context) {

    val content = WidgetPager(context, dotColor, isStack = false)
    val pages get() = content.pages.filterIsInstance<HomeWidgetsLayout>()
    val widgets get() = pages.flatMap { it.widgets }

    var editing = false
        set(value) {
            field = value
            pages.forEach { it.editing = value }
        }

    var maxHeight = Int.MAX_VALUE
        set(value) {
            if (field != value) {
                field = value
                requestLayout()
            }
        }

    var gestureTarget: View? = null

    /** Tap on the space between widgets while editing. */
    var onEmptyTap: () -> Unit = {}

    private enum class Mode {
        /** Not decided yet, or the widget is using the touch. */
        NONE,

        /** Touch started next to a widget: both the launcher and scrolling follow it until it's clear which it is. */
        BESIDE_WIDGET,
        SCROLL,
        PAGES,
        LAUNCHER
    }

    private var mode = Mode.NONE
    private var down: MotionEvent? = null
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    init {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_NEVER
        isFocusable = false
        addView(content, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        content.onPageChanged = { smoothScrollTo(0, 0) }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val limit = when (MeasureSpec.getMode(heightMeasureSpec)) {
            MeasureSpec.UNSPECIFIED -> maxHeight
            else -> minOf(maxHeight, MeasureSpec.getSize(heightMeasureSpec))
        }
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(limit.coerceAtMost(MAX_MEASURE), MeasureSpec.AT_MOST))
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        content.visibleBottom = scrollY + height
    }

    override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
        super.onScrollChanged(l, t, oldl, oldt)
        content.visibleBottom = t + height
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                mode = Mode.NONE
                down?.recycle()
                down = MotionEvent.obtain(ev)
            }

            MotionEvent.ACTION_MOVE -> {
                val swipe = swipeOf(ev)
                if (swipe != null && !editing) {
                    if (contentScrolls(swipe)) return false
                    if (!canScrollHere(swipe)) {
                        mode = Mode.LAUNCHER
                        down?.let(::sendToLauncher)
                        sendToLauncher(ev)
                        return true
                    }
                }
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (editing) {
            if (mode == Mode.NONE && ev.actionMasked == MotionEvent.ACTION_MOVE) {
                swipeOf(ev)?.let { mode = if (turnsPage(it)) Mode.PAGES else Mode.SCROLL }
                if (mode == Mode.PAGES) {
                    cancelled(ev) { super.onTouchEvent(it) }
                    content.startDrag(ev)
                }
            }
            if (mode == Mode.PAGES) return content.onTouchEvent(ev)
            if (ev.actionMasked == MotionEvent.ACTION_UP && swipeOf(ev) == null) onEmptyTap()
            return super.onTouchEvent(ev)
        }
        // Only reached with DOWN when no widget took it
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) mode = Mode.BESIDE_WIDGET

        if (mode == Mode.BESIDE_WIDGET && ev.actionMasked == MotionEvent.ACTION_MOVE) {
            swipeOf(ev)?.let { swipe ->
                mode = when {
                    turnsPage(swipe) -> Mode.PAGES
                    canScrollHere(swipe) -> Mode.SCROLL
                    else -> Mode.LAUNCHER
                }
                cancelled(ev) {
                    if (mode != Mode.LAUNCHER) sendToLauncher(it)
                    if (mode != Mode.SCROLL) super.onTouchEvent(it)
                }
                if (mode == Mode.PAGES) content.startDrag(ev)
            }
        }
        if (mode == Mode.PAGES) return content.onTouchEvent(ev)
        if (mode == Mode.BESIDE_WIDGET || mode == Mode.LAUNCHER) sendToLauncher(ev)
        if (mode != Mode.LAUNCHER) super.onTouchEvent(ev)
        return true
    }

    private inline fun cancelled(ev: MotionEvent, send: (MotionEvent) -> Unit) {
        val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
        send(cancel)
        cancel.recycle()
    }

    private fun sendToLauncher(ev: MotionEvent) {
        gestureTarget?.dispatchTouchEvent(ev)
    }

    private class Swipe(val horizontal: Boolean, val direction: Int)

    /** The swipe so far, or null if the finger hasn't really moved. */
    private fun swipeOf(ev: MotionEvent): Swipe? {
        val start = down ?: return null
        val dx = ev.x - start.x
        val dy = ev.y - start.y
        if (maxOf(abs(dx), abs(dy)) <= touchSlop) return null
        val horizontal = abs(dx) > abs(dy)
        // Content scrolls against the finger
        return Swipe(horizontal, if ((if (horizontal) dx else dy) < 0) 1 else -1)
    }

    private fun turnsPage(swipe: Swipe) = swipe.horizontal && content.canScrollHorizontally(swipe.direction)

    private fun canScrollHere(swipe: Swipe) = !swipe.horizontal && canScrollVertically(swipe.direction)

    /** Whether a widget, a stack or the pages can use the swipe. */
    private fun contentScrolls(swipe: Swipe): Boolean {
        val start = down ?: return false
        return content.scrollsAt(start.x + scrollX, start.y + scrollY, swipe.horizontal, swipe.direction)
    }

    private companion object {
        // Largest size a MeasureSpec can hold
        const val MAX_MEASURE = (1 shl 30) - 1
    }
}
