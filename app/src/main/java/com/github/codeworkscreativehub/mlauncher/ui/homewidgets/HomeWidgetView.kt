package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import com.github.codeworkscreativehub.mlauncher.data.HomeWidgetEntity
import kotlin.math.abs
import kotlin.math.roundToInt

/** One spot on the home screen, holding a widget or a stack of them: its size, the long press, and the edit outline. */
@SuppressLint("ViewConstructor")
class HomeWidgetView(context: Context, private val accentColor: Int) : FrameLayout(context) {

    /** More than one is a stack. */
    var widgets = emptyList<HomeWidget>()
        private set
    private val stack = WidgetStackView(context)

    /** The widget that is showing. */
    val current get() = widgets[stack.current]

    var columns = 0
    var heightPx = 0

    /** Widgets that were just added here; the spot has yet to be made large enough for them. */
    private var unsized = emptySet<Int>()
    val needsSize get() = unsized.isNotEmpty() || columns <= 0 || heightPx <= 0

    var onLongPress: (() -> Unit)? = null

    var editing = false
        set(value) {
            field = value
            invalidate()
        }

    /** While true, the provider isn't told about size changes. It hears about the final size once. */
    var resizing = false
        set(value) {
            field = value
            if (!value) reportSize()
        }

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var longPressed = false
    private val longPressRunnable = Runnable {
        longPressed = true
        performLongClick()
    }

    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
        color = accentColor
    }
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }

    init {
        addView(stack, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        stack.onCurrentChanged = { contentDescription = widgets.getOrNull(stack.current)?.label }

        // Long clicks from accessibility services arrive here too. No vibration: the home screen has none.
        isHapticFeedbackEnabled = false
        setOnLongClickListener {
            onLongPress?.invoke()
            true
        }
    }

    /** Shows the widgets saved for this spot. [show] is the one to bring to the front. */
    fun setWidgets(saved: List<HomeWidgetEntity>, newWidgets: List<HomeWidget>, show: Int?) {
        val newUnsized = saved.filter { it.columns <= 0 || it.heightDp <= 0 }.map { it.appWidgetId }.toSet()
        val sized = saved.filter { it.appWidgetId !in newUnsized }
        val newColumns = sized.maxOfOrNull { it.columns } ?: 0
        val heightDp = sized.maxOfOrNull { it.heightDp } ?: 0
        // Returning to the home screen usually changes nothing, and then there is nothing to lay out or report
        if (show == null && newWidgets == widgets && newUnsized.isEmpty() && unsized.isEmpty() &&
            newColumns == columns && heightDp == toDp(heightPx)
        ) return
        unsized = newUnsized
        columns = newColumns
        // Keep the exact height when it is the same in dp, so it doesn't creep with rounding
        if (heightDp != toDp(heightPx)) heightPx = (heightDp * density).toInt()
        widgets = newWidgets
        stack.setViews(newWidgets.map { it.view }, show)
        requestLayout()
        post { reportSize() }
    }

    // ---- Size ----

    val canResizeWidth get() = widgets.any { it.canResizeWidth }
    val canResizeHeight get() = widgets.any { it.canResizeHeight }

    // A stack can't get too small for any of its widgets

    fun columnLimits(layoutWidth: Int, gap: Int): IntRange {
        if (!canResizeWidth) return columns..columns
        val min = widgets.maxOf { it.minColumns(layoutWidth, gap) }
        return min..widgets.minOf { it.maxColumns(layoutWidth, gap) }.coerceAtLeast(min)
    }

    fun heightLimits(available: Int): IntRange {
        if (!canResizeHeight) return heightPx..heightPx
        val min = widgets.maxOf { it.minHeight() }
        return min..widgets.minOf { it.maxHeight(available) }.coerceAtLeast(min)
    }

    /** Gives a new spot its first widget's default size, and makes a stack large enough for a widget added to it. */
    fun applySize(layoutWidth: Int, gap: Int) {
        if (columns <= 0 || heightPx <= 0) {
            val (defaultColumns, defaultHeight) = widgets.first().defaultSize(layoutWidth, gap)
            columns = defaultColumns
            heightPx = defaultHeight
        }
        if (widgets.size > 1) {
            columns = maxOf(columns, widgets.maxOf { it.minColumns(layoutWidth, gap) })
            heightPx = maxOf(heightPx, widgets.maxOf { it.minHeight() })
        }
        unsized = emptySet()
    }

    /** What to save. The position is filled in by [WidgetStacks.flatten]. */
    fun toEntities() = widgets.map {
        val isSized = it.appWidgetId !in unsized
        HomeWidgetEntity(it.appWidgetId, 0, if (isSized) columns else 0, if (isSized) toDp(heightPx) else 0)
    }

    private fun toDp(px: Int) = (px / density).roundToInt()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!resizing) post { reportSize() }
    }

    private fun reportSize() {
        if (!resizing) widgets.forEach { it.reportSize(width, height) }
    }

    // ---- Long press, without getting in the way of the widget's own buttons and lists ----

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        trackLongPress(ev)
        return longPressed
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        // Reached when the widget has nothing to tap here. DOWN was already seen above.
        if (event.actionMasked != MotionEvent.ACTION_DOWN) trackLongPress(event)
        return true
    }

    private fun trackLongPress(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                longPressed = false
                downX = ev.x
                downY = ev.y
                removeCallbacks(longPressRunnable)
                postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout().toLong())
            }

            MotionEvent.ACTION_MOVE ->
                if (abs(ev.x - downX) > touchSlop || abs(ev.y - downY) > touchSlop) removeCallbacks(longPressRunnable)

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> removeCallbacks(longPressRunnable)
        }
    }

    override fun requestDisallowInterceptTouchEvent(disallowIntercept: Boolean) {
        // A list inside the widget started scrolling, or the stack is being swiped
        if (disallowIntercept) removeCallbacks(longPressRunnable)
        super.requestDisallowInterceptTouchEvent(disallowIntercept)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(longPressRunnable)
        super.onDetachedFromWindow()
    }

    // ---- Edit outline ----

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (!editing) return
        val inset = HANDLE_RADIUS_DP * density
        val radius = 12 * density
        canvas.drawRoundRect(inset, inset, width - inset, height - inset, radius, radius, outlinePaint)
        if (canResizeWidth) canvas.drawCircle(width - inset, height / 2f, inset, handlePaint)
        if (canResizeHeight) canvas.drawCircle(width / 2f, height - inset, inset, handlePaint)
    }

    companion object {
        private const val HANDLE_RADIUS_DP = 6f
    }
}
