package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.Gravity
import android.view.View
import android.widget.TextView
import com.github.codeworkscreativehub.common.AppLogger
import com.github.codeworkscreativehub.common.getLocalizedString
import com.github.codeworkscreativehub.mlauncher.R

/** A single widget: what shows it and how large its provider lets it be. */
class HomeWidget(
    private val context: Context,
    val appWidgetId: Int,
    /** Null while the widget's app is unavailable; a placeholder keeps its spot and saved size. */
    var info: AppWidgetProviderInfo?,
    private val hostView: AppWidgetHostView?,
    accentColor: Int
) {

    private val density = context.resources.displayMetrics.density

    val label: String = info?.loadLabel(context.packageManager) ?: getLocalizedString(R.string.home_widgets_unavailable)

    val view: View = hostView ?: TextView(context).apply {
        text = getLocalizedString(R.string.home_widgets_unavailable)
        gravity = Gravity.CENTER
        setTextColor(accentColor)
    }

    val canResizeWidth get() = resizes(AppWidgetProviderInfo.RESIZE_HORIZONTAL)
    val canResizeHeight get() = resizes(AppWidgetProviderInfo.RESIZE_VERTICAL)

    private fun resizes(direction: Int) = ((info?.resizeMode ?: 0) and direction) != 0

    fun minColumns(layoutWidth: Int, gap: Int): Int {
        val info = info ?: return 1
        val width = if (canResizeWidth) smallest(info.minResizeWidth, info.minWidth) else info.minWidth
        return WidgetArrangement.columnsFor(width + paddingX, layoutWidth, gap)
    }

    fun maxColumns(layoutWidth: Int, gap: Int): Int {
        val info = info
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info != null && canResizeWidth && info.maxResizeWidth > 0) {
            WidgetArrangement.columnsWithin(info.maxResizeWidth + paddingX, layoutWidth, gap)
        } else {
            WidgetArrangement.COLUMNS
        }
    }

    fun minHeight(): Int {
        val lowest = (MIN_HEIGHT_DP * density).toInt()
        val info = info ?: return lowest
        val height = if (canResizeHeight) smallest(info.minResizeHeight, info.minHeight) else info.minHeight
        return (height + paddingY).coerceAtLeast(lowest)
    }

    fun maxHeight(available: Int): Int {
        val info = info
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info != null && canResizeHeight && info.maxResizeHeight > 0) {
            (info.maxResizeHeight + paddingY).coerceAtMost(available)
        } else {
            available
        }
    }

    /** Columns and height in pixels the provider asks for. */
    fun defaultSize(layoutWidth: Int, gap: Int): Pair<Int, Int> {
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
        return WidgetArrangement.columnsFor(width, layoutWidth, gap) to height
    }

    // A resize minimum of 0, or one above the normal minimum, means "not set"
    private fun smallest(resizeMin: Int, min: Int) = if (resizeMin in 1..min) resizeMin else min

    private val paddingX get() = hostView?.let { it.paddingLeft + it.paddingRight } ?: 0
    private val paddingY get() = hostView?.let { it.paddingTop + it.paddingBottom } ?: 0

    /** Tells the provider the current size. The host view skips the call when nothing changed. */
    fun reportSize(width: Int, height: Int) {
        if (hostView == null || width == 0 || height == 0) return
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

    private companion object {
        const val TAG = "HomeWidget"
        const val MIN_HEIGHT_DP = 40
    }
}
