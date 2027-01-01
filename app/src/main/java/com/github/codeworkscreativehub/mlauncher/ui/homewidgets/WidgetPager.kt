package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.DecelerateInterpolator
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import kotlin.math.abs

/**
 * Shows one of several views at a time and swipes sideways between them. Used for the widget pages and, inside
 * them, for stacks. Every view stays alive, so widgets keep their state and updates while out of sight.
 */
@SuppressLint("ViewConstructor")
class WidgetPager(context: Context, private val dotColor: Int, private val isStack: Boolean) : ViewGroup(context) {

    /** In display order, which can differ from the order of the children. */
    var pages = emptyList<View>()
        private set
    var current = 0
        private set
    var onPageChanged: () -> Unit = {}

    /** Space below the pages for their dots. The dots of a stack lie on top of the widget instead. */
    val dotsHeight get() = if (!isStack && pages.size > 1) (DOTS_HEIGHT_DP * density).toInt() else 0

    /** Bottom of the visible part, where the dots go. */
    var visibleBottom = Int.MAX_VALUE
        set(value) {
            if (field != value) {
                field = value
                if (pages.size > 1) invalidate()
            }
        }

    /** The dots of a stack otherwise show only during a swipe and shortly after. */
    var keepDots = false
        set(value) {
            if (field != value) {
                field = value
                flashDots()
            }
        }

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val minFling = ViewConfiguration.get(context).scaledMinimumFlingVelocity
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var slide: ValueAnimator? = null
    private var fade: ValueAnimator? = null
    private var dotsAlpha = 0f
    private var velocity: VelocityTracker? = null
    private var dragging = false
    private var downX = 0f
    private var downY = 0f
    private var dragX = 0f
    private var dragScroll = 0
    private var dragPage = 0

    /** Shows [views], going to [show] or else staying at the view that is on screen now. */
    fun setPages(views: List<View>, show: Int? = null) {
        if (views == pages && show == null) return
        val shown = pages.getOrNull(current)
        endDrag()
        slide?.cancel()
        pages.filter { it !in views && it.parent === this }.forEach(::removeView)
        views.filter { it.parent !== this }.forEach {
            (it.parent as? ViewGroup)?.removeView(it)
            addView(it)
        }
        pages = views
        current = (show ?: views.indexOf(shown).takeIf { it >= 0 } ?: current).coerceIn(0, views.lastIndex.coerceAtLeast(0))
        flashDots()
        requestLayout()
        onPageChanged()
    }

    private fun goTo(page: Int) {
        val changed = page != current
        current = page
        slide?.cancel()
        slide = ValueAnimator.ofInt(scrollX, page * width).apply {
            duration = 220
            interpolator = DecelerateInterpolator()
            addUpdateListener { scrollTo(it.animatedValue as Int, 0) }
            start()
        }
        flashDots()
        if (changed) onPageChanged()
    }

    override fun canScrollHorizontally(direction: Int) = current + (if (direction < 0) -1 else 1) in pages.indices

    // ---- Layout ----

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val fixed = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY
        val childWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
        val childHeight = if (fixed) heightMeasureSpec else MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        pages.forEach { it.measure(childWidth, childHeight) }
        // As tall as the tallest page, so the app list below doesn't jump while swiping
        val height = if (fixed) MeasureSpec.getSize(heightMeasureSpec) else (pages.maxOfOrNull { it.measuredHeight } ?: 0) + dotsHeight
        setMeasuredDimension(width, height)
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val width = r - l
        pages.forEachIndexed { index, page ->
            page.layout(index * width, 0, (index + 1) * width, page.measuredHeight)
        }
        if (!dragging && slide?.isRunning != true) scrollTo(current * width, 0)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        if (w != oldw) slide?.cancel()
    }

    // ---- Swiping ----

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                endDrag()
                downX = ev.x
                downY = ev.y
            }

            MotionEvent.ACTION_MOVE -> dragIfSwiped(ev)
        }
        return dragging
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            // A stack follows the finger also where its widget has nothing to tap.
            // Next to widgets, HomeWidgetsScrollView decides who gets the touch.
            MotionEvent.ACTION_DOWN -> return isStack && pages.size > 1

            MotionEvent.ACTION_MOVE -> {
                dragIfSwiped(event)
                if (dragging) {
                    velocity?.addMovement(event)
                    scrollTo((dragScroll + dragX - event.x).toInt().coerceIn(0, pages.lastIndex.coerceAtLeast(0) * width), 0)
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                velocity?.addMovement(event)
                velocity?.computeCurrentVelocity(1000)
                val speed = if (event.actionMasked == MotionEvent.ACTION_UP) velocity?.xVelocity ?: 0f else 0f
                endDrag()
                goTo(WidgetPages.pageAfterSwipe(scrollX, width, speed, minFling, dragPage, pages.lastIndex))
            }
        }
        return true
    }

    private fun dragIfSwiped(ev: MotionEvent) {
        if (dragging) return
        val dx = ev.x - downX
        if (abs(dx) <= touchSlop || abs(dx) <= abs(ev.y - downY)) return
        val direction = if (dx < 0) 1 else -1
        // A stack or a widget that scrolls sideways goes first; at its end the swipe turns the page
        if (canScrollHorizontally(direction) && !childScrollsAt(downX, downY, true, direction)) startDrag(ev)
    }

    fun startDrag(ev: MotionEvent) {
        slide?.cancel()
        dragging = true
        dragX = ev.x
        dragScroll = scrollX
        dragPage = current
        velocity = VelocityTracker.obtain().apply { addMovement(ev) }
        parent?.requestDisallowInterceptTouchEvent(true)
        flashDots()
    }

    private fun endDrag() {
        dragging = false
        velocity?.recycle()
        velocity = null
    }

    override fun onDetachedFromWindow() {
        slide?.cancel()
        fade?.cancel()
        dotsAlpha = 0f
        super.onDetachedFromWindow()
    }

    // ---- Dots ----

    private fun flashDots() {
        fade?.cancel()
        dotsAlpha = 1f
        invalidate()
        if (!isStack || keepDots) return
        fade = ValueAnimator.ofFloat(1f, 0f).apply {
            startDelay = 1200
            duration = 300
            addUpdateListener {
                dotsAlpha = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (pages.size < 2 || (isStack && dotsAlpha == 0f)) return
        val alpha = if (isStack) dotsAlpha else 1f
        val radius = 2.5f * density
        val step = minOf(10 * density, width.toFloat() / (pages.size + 1))
        val half = DOTS_HEIGHT_DP * density / 2
        // While editing, the resize handle is at the bottom
        val y = minOf(height, visibleBottom) - half - (if (keepDots) 10 * density else 0f)
        val first = scrollX + width / 2f - step * (pages.size - 1) / 2
        // On top of a widget the dots need a background to stand out
        val onWidget = isStack || visibleBottom < height
        if (onWidget) {
            dotPaint.color = Color.argb((110 * alpha).toInt(), 0, 0, 0)
            val pad = 7 * density
            canvas.drawRoundRect(first - pad, y - pad, first + step * (pages.size - 1) + pad, y + pad, pad, pad, dotPaint)
        }
        pages.indices.forEach {
            val strength = if (it == current) 255 else 100
            dotPaint.color = ColorUtils.setAlphaComponent(if (onWidget) Color.WHITE else dotColor, (strength * alpha).toInt())
            canvas.drawCircle(first + it * step, y, radius, dotPaint)
        }
    }

    // ---- Accessibility services turn pages with scroll actions ----

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.isScrollable = pages.size > 1
        if (canScrollHorizontally(1)) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        if (canScrollHorizontally(-1)) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val direction = when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 1
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -1
            else -> return super.performAccessibilityAction(action, arguments)
        }
        if (!canScrollHorizontally(direction)) return false
        goTo(current + direction)
        return true
    }

    private companion object {
        const val DOTS_HEIGHT_DP = 18
    }
}

/** Whether something at ([x], [y]) in this view, or the view itself, can scroll that way. */
internal fun View.scrollsAt(x: Float, y: Float, horizontal: Boolean, direction: Int): Boolean =
    (if (horizontal) canScrollHorizontally(direction) else canScrollVertically(direction)) ||
            (this is ViewGroup && childScrollsAt(x, y, horizontal, direction))

internal fun ViewGroup.childScrollsAt(x: Float, y: Float, horizontal: Boolean, direction: Int): Boolean =
    (0 until childCount).map(::getChildAt).any {
        val childX = x + scrollX - it.left
        val childY = y + scrollY - it.top
        it.isVisible && childX >= 0 && childX < it.width && childY >= 0 && childY < it.height &&
                it.scrollsAt(childX, childY, horizontal, direction)
    }
