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
 * Shows one of several views at a time. Used for the widget pages, which a launcher gesture turns, and inside
 * them for stacks, which are swiped through. Every view stays alive, so widgets keep their state and updates while out of sight.
 */
@SuppressLint("ViewConstructor")
class WidgetPager(context: Context, private val isStack: Boolean) : ViewGroup(context) {

    /** In display order, which can differ from the order of the children. */
    var pages = emptyList<View>()
        private set
    var current = 0
        private set
    var onPageChanged: () -> Unit = {}

    /** Bottom of the visible part, where the dots go. */
    var visibleBottom = Int.MAX_VALUE
        set(value) {
            if (field != value) {
                field = value
                if (pages.size > 1) invalidate()
            }
        }

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val minFling = ViewConfiguration.get(context).scaledMinimumFlingVelocity
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var slide: ValueAnimator? = null
    private var fade: ValueAnimator? = null

    /** The dots show only while another page comes on screen and shortly after. */
    private var dotsAlpha = 0f
    private val fadeDots = Runnable {
        fade = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 300
            addUpdateListener {
                dotsAlpha = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }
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
        hideDots()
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
        showDots()
        postDelayed(fadeDots, 1200)
        if (changed) onPageChanged()
    }

    /** Goes to the next (1) or previous (-1) page, and around at the ends so that one gesture reaches every page. */
    fun turn(direction: Int) {
        if (pages.size > 1) goTo((current + direction).mod(pages.size))
    }

    private fun hasPage(direction: Int) = current + (if (direction < 0) -1 else 1) in pages.indices

    /** Only a stack takes swipes. Over pages they stay launcher gestures. */
    override fun canScrollHorizontally(direction: Int) = isStack && hasPage(direction)

    // ---- Layout ----

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val fixed = MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY
        val childWidth = MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY)
        val childHeight = if (fixed) heightMeasureSpec else MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        pages.forEach { it.measure(childWidth, childHeight) }
        // As tall as the tallest page, so the app list below doesn't jump when the page changes
        val height = if (fixed) MeasureSpec.getSize(heightMeasureSpec) else pages.maxOfOrNull { it.measuredHeight } ?: 0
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
        // A widget that scrolls sideways goes first
        if (canScrollHorizontally(direction) && !childScrollsAt(downX, downY, true, direction)) startDrag(ev)
    }

    private fun startDrag(ev: MotionEvent) {
        slide?.cancel()
        dragging = true
        dragX = ev.x
        dragScroll = scrollX
        dragPage = current
        velocity = VelocityTracker.obtain().apply { addMovement(ev) }
        parent?.requestDisallowInterceptTouchEvent(true)
        showDots()
    }

    private fun endDrag() {
        dragging = false
        velocity?.recycle()
        velocity = null
    }

    override fun onDetachedFromWindow() {
        slide?.cancel()
        hideDots()
        super.onDetachedFromWindow()
    }

    // ---- Dots ----

    private fun showDots() {
        removeCallbacks(fadeDots)
        fade?.cancel()
        dotsAlpha = 1f
        invalidate()
    }

    private fun hideDots() {
        removeCallbacks(fadeDots)
        fade?.cancel()
        dotsAlpha = 0f
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (pages.size < 2 || dotsAlpha == 0f) return
        val radius = 2.5f * density
        val step = minOf(10 * density, width.toFloat() / (pages.size + 1))
        val half = DOTS_HEIGHT_DP * density / 2
        val y = minOf(height, visibleBottom) - half
        val first = scrollX + width / 2f - step * (pages.size - 1) / 2
        // The dots lie on top of widgets and need a background to stand out
        dotPaint.color = Color.argb((110 * dotsAlpha).toInt(), 0, 0, 0)
        val pad = 7 * density
        canvas.drawRoundRect(first - pad, y - pad, first + step * (pages.size - 1) + pad, y + pad, pad, pad, dotPaint)
        pages.indices.forEach {
            val strength = if (it == current) 255 else 100
            dotPaint.color = ColorUtils.setAlphaComponent(Color.WHITE, (strength * dotsAlpha).toInt())
            canvas.drawCircle(first + it * step, y, radius, dotPaint)
        }
    }

    // ---- Accessibility services turn pages with scroll actions ----

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.isScrollable = pages.size > 1
        if (hasPage(1)) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        if (hasPage(-1)) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val direction = when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 1
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -1
            else -> return super.performAccessibilityAction(action, arguments)
        }
        if (!hasPage(direction)) return false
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
