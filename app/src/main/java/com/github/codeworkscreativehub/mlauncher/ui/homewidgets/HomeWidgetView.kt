package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import android.widget.TextView
import com.github.codeworkscreativehub.common.AppLogger
import com.github.codeworkscreativehub.common.getLocalizedString
import com.github.codeworkscreativehub.mlauncher.R
import com.github.codeworkscreativehub.mlauncher.data.HomeWidgetEntity
import kotlin.math.abs
import kotlin.math.roundToInt

/** One widget on the home screen: its host view, its size, the long press, and the outline while editing. */
@SuppressLint("ViewConstructor")
class HomeWidgetView(
    context: Context,
    val appWidgetId: Int,
    /** Null while the widget's app is unavailable; a placeholder keeps its spot and saved size. */
    var info: AppWidgetProviderInfo?,
    private val hostView: AppWidgetHostView?,
    private val accentColor: Int
) : FrameLayout(context) {

    var columns = 0
    var heightPx = 0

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
        if (hostView != null) {
            addView(hostView, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        } else {
            addView(TextView(context).apply {
                text = getLocalizedString(R.string.home_widgets_unavailable)
                gravity = Gravity.CENTER
                setTextColor(accentColor)
            }, LayoutParams(MATCH_PARENT, MATCH_PARENT))
        }
        contentDescription = info?.loadLabel(context.packageManager)
            ?: getLocalizedString(R.string.home_widgets_unavailable)

        // Long clicks from accessibility services arrive here too. No vibration: the home screen has none.
        isHapticFeedbackEnabled = false
        setOnLongClickListener {
            onLongPress?.invoke()
            true
        }
    }

    // ---- Size ----

    val canResizeWidth get() = resizes(AppWidgetProviderInfo.RESIZE_HORIZONTAL)
    val canResizeHeight get() = resizes(AppWidgetProviderInfo.RESIZE_VERTICAL)

    private fun resizes(direction: Int) = ((info?.resizeMode ?: 0) and direction) != 0

    fun columnLimits(layoutWidth: Int, gap: Int): IntRange {
        val info = info
        if (info == null || !canResizeWidth) return columns..columns
        val min = smallest(info.minResizeWidth, info.minWidth) + paddingX
        val minColumns = WidgetArrangement.columnsFor(min, layoutWidth, gap)
        val maxColumns = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.maxResizeWidth > 0) {
            WidgetArrangement.columnsWithin(info.maxResizeWidth + paddingX, layoutWidth, gap)
        } else {
            WidgetArrangement.COLUMNS
        }
        return minColumns..maxColumns.coerceAtLeast(minColumns)
    }

    fun heightLimits(available: Int): IntRange {
        val info = info
        if (info == null || !canResizeHeight) return heightPx..heightPx
        val min = (smallest(info.minResizeHeight, info.minHeight) + paddingY).coerceAtLeast((MIN_HEIGHT_DP * density).toInt())
        val max = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.maxResizeHeight > 0) {
            (info.maxResizeHeight + paddingY).coerceAtMost(available)
        } else {
            available
        }
        return min..max.coerceAtLeast(min)
    }

    /** Sizes a new widget the way its provider asks for. */
    fun applyDefaultSize(layoutWidth: Int, gap: Int) {
        var width = layoutWidth
        var height = (MIN_HEIGHT_DP * density).toInt()
        val info = info
        if (info != null) {
            width = info.minWidth
            height = maxOf(height, info.minHeight)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellWidth > 0 && info.targetCellHeight > 0) {
                // Android's formulas for the size of n launcher cells
                width = maxOf(width, ((73 * info.targetCellWidth - 16) * density).toInt())
                height = maxOf(height, ((66 * info.targetCellHeight - 15) * density).toInt())
            }
            width += paddingX
            height += paddingY
        }
        columns = WidgetArrangement.columnsFor(width, layoutWidth, gap)
        heightPx = height
    }

    fun toEntity(position: Int) =
        HomeWidgetEntity(appWidgetId, position, columns, (heightPx / density).roundToInt())

    // A resize minimum of 0, or one above the normal minimum, means "not set"
    private fun smallest(resizeMin: Int, min: Int) = if (resizeMin in 1..min) resizeMin else min

    private val paddingX get() = hostView?.let { it.paddingLeft + it.paddingRight } ?: 0
    private val paddingY get() = hostView?.let { it.paddingTop + it.paddingBottom } ?: 0

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!resizing) post { reportSize() }
    }

    /** Tells the provider the current size. The host view skips the call when nothing changed. */
    private fun reportSize() {
        if (hostView == null || width == 0 || height == 0 || resizing) return
        val widthDp = width / density
        val heightDp = height / density
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                hostView.updateAppWidgetSize(Bundle(), listOf(SizeF(widthDp, heightDp)))
            } else {
                @Suppress("DEPRECATION")
                hostView.updateAppWidgetSize(null, widthDp.toInt(), heightDp.toInt(), widthDp.toInt(), heightDp.toInt())
            }
        } catch (e: Exception) {
            AppLogger.e(TAG, "Could not report size of widget $appWidgetId", e)
        }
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
        // A list inside the widget started scrolling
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
        private const val TAG = "HomeWidgetView"
        private const val MIN_HEIGHT_DP = 40
        private const val HANDLE_RADIUS_DP = 6f
    }
}
