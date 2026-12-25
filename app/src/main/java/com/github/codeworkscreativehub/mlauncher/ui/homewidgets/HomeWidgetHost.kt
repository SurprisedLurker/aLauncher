package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import android.app.Activity
import android.app.ActivityOptions
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.widget.RemoteViews
import com.github.codeworkscreativehub.common.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor

/** Hosts the widgets above the home screen app list. Separate from the widget page, which has its own host. */
class HomeWidgetHost(
    context: Context,
    private val onWidgetsChanged: () -> Unit = {}
) : AppWidgetHost(context.applicationContext, HOST_ID) {

    override fun onCreateView(context: Context, appWidgetId: Int, appWidget: AppWidgetProviderInfo?): AppWidgetHostView =
        SafeWidgetHostView(context).apply {
            // Inflate widget layouts off the main thread
            setExecutor(Dispatchers.Default.asExecutor())
        }

    override fun onProvidersChanged() {
        super.onProvidersChanged()
        onWidgetsChanged()
    }

    override fun startListening() {
        try {
            super.startListening()
        } catch (e: Exception) {
            // Thrown when a widget's pending update is too large; its next update arrives as usual
            AppLogger.e(TAG, "startListening failed", e)
        }
    }

    override fun stopListening() {
        try {
            super.stopListening()
        } catch (e: Exception) {
            AppLogger.e(TAG, "stopListening failed", e)
        }
    }

    public override fun clearViews() = super.clearViews()

    /** Widgets the system has for this launcher, or null if it can't say. */
    fun knownIds(): Set<Int>? = try {
        appWidgetIds.toSet()
    } catch (e: Exception) {
        AppLogger.e(TAG, "Could not read widget IDs", e)
        null
    }

    /** Opens the widget's own settings. Goes through the host, so it also works for non-exported activities. */
    fun startConfigure(activity: Activity, appWidgetId: Int, requestCode: Int): Boolean = try {
        startAppWidgetConfigureActivityForResult(activity, appWidgetId, 0, requestCode, launchOptions())
        true
    } catch (e: Exception) {
        AppLogger.e(TAG, "Could not open settings for widget $appWidgetId", e)
        false
    }

    private fun launchOptions(): Bundle? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return null
        @Suppress("DEPRECATION")
        return ActivityOptions.makeBasic()
            .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
            .toBundle()
    }

    companion object {
        private const val TAG = "HomeWidgetHost"

        /** Never change: saved widget IDs belong to this host. */
        private const val HOST_ID = 1024
    }
}

/** A misbehaving widget must not take the launcher down with it. */
open class SafeWidgetHostView(context: Context) : AppWidgetHostView(WidgetInflationContext(context)) {

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        try {
            super.onLayout(changed, left, top, right, bottom)
        } catch (e: RuntimeException) {
            AppLogger.e("HomeWidgetHost", "Widget $appWidgetId failed to lay out", e)
            // Layout 0 can't inflate, which makes the host view show the system's "couldn't add widget" message
            val packageName = appWidgetInfo?.provider?.packageName ?: context.packageName
            post { updateAppWidget(RemoteViews(packageName, 0)) }
        }
    }
}

/**
 * The activity's inflater swaps in AppCompat/Material views, which would change how widgets look.
 * This hands widgets the platform inflater but keeps the activity for starting activities.
 */
private class WidgetInflationContext(base: Context) : ContextWrapper(base) {
    private val inflater by lazy { LayoutInflater.from(base.applicationContext).cloneInContext(this) }

    override fun getSystemService(name: String): Any? =
        if (name == LAYOUT_INFLATER_SERVICE) inflater else super.getSystemService(name)
}
