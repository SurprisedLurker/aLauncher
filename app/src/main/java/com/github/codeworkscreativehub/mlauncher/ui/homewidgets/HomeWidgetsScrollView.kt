package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.core.view.isVisible
import kotlin.math.abs

/**
 * Holds the widgets and scrolls them only when they don't fit. Swipes that neither the widget nor this view
 * can use are passed to [gestureTarget], so the launcher's gestures also work on top of widgets.
 */
@SuppressLint("ViewConstructor")
class HomeWidgetsScrollView(context: Context, val content: HomeWidgetsLayout) : ScrollView(context) {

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
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val limit = when (MeasureSpec.getMode(heightMeasureSpec)) {
            MeasureSpec.UNSPECIFIED -> maxHeight
            else -> minOf(maxHeight, MeasureSpec.getSize(heightMeasureSpec))
        }
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(limit.coerceAtMost(MAX_MEASURE), MeasureSpec.AT_MOST))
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
                if (swipe != null && !content.editing) {
                    if (widgetScrolls(swipe)) return false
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
        if (content.editing) {
            if (ev.actionMasked == MotionEvent.ACTION_UP && swipeOf(ev) == null) onEmptyTap()
            return super.onTouchEvent(ev)
        }
        // Only reached with DOWN when no widget took it
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) mode = Mode.BESIDE_WIDGET

        if (mode == Mode.BESIDE_WIDGET && ev.actionMasked == MotionEvent.ACTION_MOVE) {
            swipeOf(ev)?.let { swipe ->
                mode = if (canScrollHere(swipe)) Mode.SCROLL else Mode.LAUNCHER
                val cancel = MotionEvent.obtain(ev).apply { action = MotionEvent.ACTION_CANCEL }
                if (mode == Mode.SCROLL) sendToLauncher(cancel) else super.onTouchEvent(cancel)
                cancel.recycle()
            }
        }
        if (mode == Mode.BESIDE_WIDGET || mode == Mode.LAUNCHER) sendToLauncher(ev)
        if (mode != Mode.LAUNCHER) super.onTouchEvent(ev)
        return true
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

    private fun canScrollHere(swipe: Swipe) = !swipe.horizontal && canScrollVertically(swipe.direction)

    private fun widgetScrolls(swipe: Swipe): Boolean {
        val start = down ?: return false
        return scrollsAt(content, start.x + scrollX, start.y + scrollY, swipe)
    }

    private fun scrollsAt(view: View, x: Float, y: Float, swipe: Swipe): Boolean {
        val scrolls = if (swipe.horizontal) view.canScrollHorizontally(swipe.direction) else view.canScrollVertically(swipe.direction)
        if (scrolls) return true
        if (view !is ViewGroup) return false
        return (0 until view.childCount).map(view::getChildAt).any {
            val childX = x + view.scrollX - it.left
            val childY = y + view.scrollY - it.top
            it.isVisible && childX >= 0 && childX < it.width && childY >= 0 && childY < it.height &&
                    scrollsAt(it, childX, childY, swipe)
        }
    }

    private companion object {
        // Largest size a MeasureSpec can hold
        const val MAX_MEASURE = (1 shl 30) - 1
    }
}
