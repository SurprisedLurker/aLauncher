package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import android.annotation.SuppressLint
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.ImageView
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.github.codeworkscreativehub.common.AppLogger
import com.github.codeworkscreativehub.mlauncher.R
import com.github.codeworkscreativehub.mlauncher.databinding.ItemWidgetAppBinding
import com.github.codeworkscreativehub.mlauncher.databinding.ItemWidgetOptionBinding
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil

sealed interface WidgetRow {
    /** [loadIcon] is slow, so it is called off the main thread and only for rows on screen. */
    class App(val name: CharSequence, val loadIcon: () -> Drawable?) : WidgetRow {
        val searchName = WidgetSearch.normalize(name.toString())
    }

    class Option(val name: String, val info: AppWidgetProviderInfo) : WidgetRow {
        val searchName = WidgetSearch.normalize(name)
    }
}

/** The picker's list: each app followed by its widgets. Icons and previews load when a row comes on screen. */
class WidgetOptionsAdapter(
    private val textColor: Int,
    private val scope: CoroutineScope,
    private val onPicked: (AppWidgetProviderInfo) -> Unit
) : ListAdapter<WidgetRow, RecyclerView.ViewHolder>(SameRow) {

    private class AppHolder(val binding: ItemWidgetAppBinding) : RecyclerView.ViewHolder(binding.root) {
        var iconJob: Job? = null
    }

    private class OptionHolder(val binding: ItemWidgetOptionBinding) : RecyclerView.ViewHolder(binding.root) {
        var previewJob: Job? = null
    }

    override fun getItemViewType(position: Int) = if (getItem(position) is WidgetRow.App) TYPE_APP else TYPE_OPTION

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return if (viewType == TYPE_APP) {
            AppHolder(ItemWidgetAppBinding.inflate(inflater, parent, false).apply { appName.setTextColor(textColor) })
        } else {
            OptionHolder(ItemWidgetOptionBinding.inflate(inflater, parent, false).apply {
                widgetName.setTextColor(textColor)
                widgetSize.setTextColor(textColor)
            })
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        when (val row: WidgetRow = getItem(position)) {
            is WidgetRow.App -> bindApp(holder as AppHolder, row)
            is WidgetRow.Option -> bindOption(holder as OptionHolder, row)
        }
    }

    private fun bindApp(holder: AppHolder, row: WidgetRow.App) {
        holder.binding.appName.text = row.name
        holder.binding.appIcon.setImageDrawable(null)
        holder.iconJob?.cancel()
        holder.iconJob = scope.launch {
            holder.binding.appIcon.setImageDrawable(withContext(Dispatchers.IO) { load(row.loadIcon) })
        }
    }

    private fun bindOption(holder: OptionHolder, row: WidgetRow.Option) {
        val context = holder.itemView.context
        holder.binding.widgetName.text = row.name
        holder.binding.widgetSize.text = sizeLabel(context, row.info)
        holder.itemView.setOnClickListener { onPicked(row.info) }
        holder.binding.preview.removeAllViews()
        holder.previewJob?.cancel()
        holder.previewJob = scope.launch {
            val image = withContext(Dispatchers.IO) { load { row.info.loadPreviewImage(context, 0) } }
            val preview = image?.let { imageView(context, it) }
                ?: layoutPreview(context, row.info)
                ?: withContext(Dispatchers.IO) { load { row.info.loadIcon(context, 0) } }?.let { imageView(context, it) }
                ?: return@launch
            holder.binding.preview.addView(preview)
        }
    }

    override fun onViewRecycled(holder: RecyclerView.ViewHolder) {
        when (holder) {
            is AppHolder -> {
                holder.iconJob?.cancel()
                holder.binding.appIcon.setImageDrawable(null)
            }

            is OptionHolder -> {
                holder.previewJob?.cancel()
                holder.binding.preview.removeAllViews()
            }
        }
    }

    // These resources come from other apps and can be missing or broken
    private fun load(block: () -> Drawable?): Drawable? = try {
        block()
    } catch (e: Exception) {
        AppLogger.e(TAG, "Icon or preview failed to load", e)
        null
    }

    private fun imageView(context: Context, image: Drawable) = ImageView(context).apply {
        setImageDrawable(image)
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
    }

    /** Android 12+ widgets can supply a layout in place of a picture. */
    private fun layoutPreview(context: Context, info: AppWidgetProviderInfo): View? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || info.previewLayout == 0) return null
        return try {
            PreviewHostView(context).apply {
                setAppWidget(-1, info.clone().apply { initialLayout = info.previewLayout })
                updateAppWidget(null)
                layoutParams = FrameLayout.LayoutParams(
                    info.minWidth.takeIf { it > 0 } ?: WRAP_CONTENT, MATCH_PARENT, Gravity.CENTER
                )
            }
        } catch (e: Exception) {
            AppLogger.e(TAG, "Preview layout failed", e)
            null
        }
    }

    /** Size in home screen cells, the way Android's widget guidelines count them. */
    private fun sizeLabel(context: Context, info: AppWidgetProviderInfo): String {
        val density = context.resources.displayMetrics.density
        val hasTarget = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && info.targetCellWidth > 0 && info.targetCellHeight > 0
        val width = if (hasTarget) info.targetCellWidth else ceil((info.minWidth / density + 16) / 73).toInt()
        val height = if (hasTarget) info.targetCellHeight else ceil((info.minHeight / density + 15) / 66).toInt()
        return context.getString(R.string.home_widgets_size, width.coerceAtLeast(1), height.coerceAtLeast(1))
    }

    /** Searching only hides and shows the same row objects, so rows that stay keep their loaded preview. */
    private object SameRow : DiffUtil.ItemCallback<WidgetRow>() {
        override fun areItemsTheSame(oldItem: WidgetRow, newItem: WidgetRow) = oldItem === newItem
        override fun areContentsTheSame(oldItem: WidgetRow, newItem: WidgetRow) = true
    }

    private companion object {
        const val TAG = "WidgetOptionsAdapter"
        const val TYPE_APP = 0
        const val TYPE_OPTION = 1
    }
}

/** Shows a widget without letting it take touches, so tapping it picks the row. */
private class PreviewHostView(context: Context) : SafeWidgetHostView(context) {
    override fun onInterceptTouchEvent(ev: MotionEvent?) = true

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent?) = false
}
