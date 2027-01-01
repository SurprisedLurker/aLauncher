package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.activity.OnBackPressedCallback
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.github.codeworkscreativehub.common.AppLogger
import com.github.codeworkscreativehub.common.getLocalizedString
import com.github.codeworkscreativehub.common.showLongToast
import com.github.codeworkscreativehub.mlauncher.R
import com.github.codeworkscreativehub.mlauncher.data.Constants
import com.github.codeworkscreativehub.mlauncher.data.HomeWidgetEntity
import com.github.codeworkscreativehub.mlauncher.data.Prefs
import com.github.codeworkscreativehub.mlauncher.databinding.FragmentHomeBinding
import com.github.creativecodecat.components.views.FontAppCompatTextView
import com.github.creativecodecat.components.views.FontBottomSheetDialogLocked
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shows the saved widgets between the header and the app list of the home screen.
 * Without widgets, or while they are hidden, there is no view and no listening host, and the app list is
 * laid out exactly as it is without this feature.
 */
class HomeWidgetsController(private val fragment: Fragment) {

    private val context: Context by lazy { fragment.requireActivity() }
    private val prefs by lazy { Prefs(context) }
    private val manager by lazy { AppWidgetManager.getInstance(context) }
    private val density by lazy { context.resources.displayMetrics.density }

    private var binding: FragmentHomeBinding? = null
    private var started = false
    private var syncJob: Job? = null

    /** Counts what the user changed, so that a sync which was loading meanwhile doesn't undo it on screen. */
    private var changes = 0

    /** The host and its views live and go together. They survive the home view being recreated. */
    private var host: HomeWidgetHost? = null
    private var scroller: HomeWidgetsScrollView? = null
    private var align = WidgetArrangement.Align.LEFT

    private var menu: FontBottomSheetDialogLocked? = null
    private val backCallback = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() = stopEditing()
    }

    // ---- Called by the home screen ----

    fun attach(binding: FragmentHomeBinding) {
        this.binding = binding
        fragment.requireActivity().onBackPressedDispatcher.addCallback(fragment.viewLifecycleOwner, backCallback)
        scroller?.let(::addToHome)
    }

    fun detach() {
        removeFromHome()
        binding = null
    }

    fun start() {
        started = true
        sync()
    }

    fun stop() {
        started = false
        syncJob?.cancel()
        stopEditing()
        menu?.dismiss()
        host?.stopListening()
    }

    fun setAlignment(gravity: Constants.Gravity) {
        align = when (gravity) {
            Constants.Gravity.Left -> WidgetArrangement.Align.LEFT
            Constants.Gravity.Center -> WidgetArrangement.Align.CENTER
            Constants.Gravity.Right -> WidgetArrangement.Align.RIGHT
        }
        scroller?.content?.align = align
    }

    fun stopEditing() {
        backCallback.isEnabled = false
        scroller?.content?.editing = false
    }

    // ---- Showing the saved widgets ----

    private fun sync() {
        syncJob?.cancel()
        if (!started) return
        if (!prefs.homeWidgetsVisible) {
            tearDown()
            return
        }
        syncJob = fragment.viewLifecycleOwner.lifecycleScope.launch {
            var saved: List<HomeWidgetEntity>
            var system: SystemState?
            try {
                do {
                    val changesBefore = changes
                    saved = HomeWidgetStore.getAll(context)
                    system = if (saved.isEmpty()) null else {
                        val host = requireHost()
                        withContext(Dispatchers.IO) { systemState(host, saved) }
                    }
                } while (changes != changesBefore)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e(TAG, "Loading home widgets failed", e)
                return@launch
            }
            // The order on screen may be newer than the saved one while the user is arranging
            if (scroller?.content?.editing != true) show(saved, system)
        }
    }

    /** What the system knows about the saved widgets. Every answer is a call to another process. */
    private class SystemState(val knownIds: Set<Int>?, val infos: Map<Int, AppWidgetProviderInfo?>)

    private fun systemState(host: HomeWidgetHost, saved: List<HomeWidgetEntity>) =
        SystemState(host.knownIds(), saved.associate { it.appWidgetId to manager.getAppWidgetInfo(it.appWidgetId) })

    private fun requireHost() = host ?: HomeWidgetHost(context, onWidgetsChanged = ::sync).also { host = it }

    /** [reveal] is a widget to bring to the front after the user moved it. Newly added ones are revealed anyway. */
    private fun show(saved: List<HomeWidgetEntity>, loaded: SystemState? = null, reveal: Int? = null) {
        if (saved.isEmpty()) {
            tearDown()
            return
        }
        val host = requireHost()
        val system = loaded ?: systemState(host, saved)
        val knownIds = system.knownIds
        val (known, gone) = saved.partition { knownIds == null || it.appWidgetId in knownIds }
        // The system deleted these widgets, for example because their app was uninstalled
        gone.forEach { HomeWidgetStore.remove(context, it.appWidgetId) }
        if (known.isEmpty()) {
            tearDown()
            return
        }
        val scroller = scroller ?: createScroller().also {
            scroller = it
            addToHome(it)
        }

        val current = scroller.content.widgets
        val currentSpots = current.flatMap { spot -> spot.widgets.map { it.appWidgetId to spot } }.toMap()
        val currentWidgets = current.flatMap { it.widgets }.associateBy { it.appWidgetId }
        val added = known.lastOrNull { it.columns == 0 && it.appWidgetId !in currentWidgets }?.appWidgetId
        if (added != null) tellIfNoRoom = true
        val front = reveal ?: added

        val usedSpots = mutableSetOf<HomeWidgetView>()
        val spots = WidgetStacks.group(known).map { stack ->
            val spot = stack.firstNotNullOfOrNull { widget -> currentSpots[widget.appWidgetId]?.takeIf { it !in usedSpots } }
                ?: createSpot()
            usedSpots += spot
            val widgets = stack.map { widgetFor(it.appWidgetId, system.infos[it.appWidgetId], host, currentWidgets[it.appWidgetId]) }
            spot.setWidgets(stack, widgets, stack.indexOfFirst { it.appWidgetId == front }.takeIf { it >= 0 })
            spot
        }
        scroller.content.setWidgets(spots)
        host.startListening()
    }

    private fun widgetFor(id: Int, info: AppWidgetProviderInfo?, host: HomeWidgetHost, current: HomeWidget?): HomeWidget {
        if (current != null && (current.info == null) == (info == null)) {
            current.info = info
            return current
        }
        val hostView = info?.let {
            try {
                host.createView(context, id, it)
            } catch (e: Exception) {
                AppLogger.e(TAG, "Could not create widget $id", e)
                null
            }
        }
        return HomeWidget(context, id, info, hostView, prefs.appColor)
    }

    private fun createSpot() = HomeWidgetView(context, prefs.appColor).apply {
        onLongPress = { if (!prefs.homeLocked) showMenu(this) }
    }

    private fun createScroller(): HomeWidgetsScrollView {
        val content = HomeWidgetsLayout(context)
        content.align = align
        content.onChanged = ::save
        content.onWidgetTapped = ::showMenu
        return HomeWidgetsScrollView(context, content).apply { onEmptyTap = ::stopEditing }
    }

    /** The widgets as they are on screen, which can be newer than what is saved. */
    private fun onScreen() = WidgetStacks.flatten(scroller?.content?.widgets.orEmpty().map { it.toEntities() })

    private fun save() = save(onScreen())

    private fun save(widgets: List<HomeWidgetEntity>) {
        changes++
        HomeWidgetStore.save(context, widgets)
    }

    private fun rearrange(reveal: Int? = null, change: (List<HomeWidgetEntity>) -> List<HomeWidgetEntity>) {
        val widgets = change(onScreen())
        save(widgets)
        show(widgets, reveal = reveal)
    }

    private fun tearDown() {
        stopEditing()
        removeFromHome()
        scroller = null
        host?.stopListening()
        host?.clearViews()
        host = null
    }

    // ---- Placement ----

    private fun addToHome(scroller: HomeWidgetsScrollView) {
        val home = binding ?: return
        val side = (SIDE_MARGIN_DP * density).toInt()
        home.mainLayout.withoutTransition {
            addView(scroller, indexOfChild(home.homeAppsLayout), FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                leftMargin = side
                rightMargin = side
            })
        }
        scroller.gestureTarget = home.touchArea
        placementTries = 0
        rowHeight = null
        scroller.viewTreeObserver.addOnGlobalLayoutListener(layoutDone)
        scroller.viewTreeObserver.addOnPreDrawListener(placement)
    }

    private fun removeFromHome() {
        val home = binding ?: return
        val scroller = scroller ?: return
        home.mainLayout.viewTreeObserver.removeOnGlobalLayoutListener(layoutDone)
        home.mainLayout.viewTreeObserver.removeOnPreDrawListener(placement)
        scroller.gestureTarget = null
        home.mainLayout.withoutTransition { removeView(scroller) }
        resetApps(home)
    }

    private fun resetApps(home: FragmentHomeBinding) {
        home.homeAppsLayout.updatePadding(top = (APPS_TOP_PADDING_DP * density).toInt())
        home.homeAppsLayout.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = 0 }
    }

    private inline fun ViewGroup.withoutTransition(block: ViewGroup.() -> Unit) {
        val transition = layoutTransition
        layoutTransition = null
        block()
        layoutTransition = transition
    }

    private var placementTries = 0

    /** Height of the tallest app row, or null to measure again. Rows only change their height in a layout pass. */
    private var rowHeight: Int? = null
    private val layoutDone = ViewTreeObserver.OnGlobalLayoutListener { rowHeight = null }

    /** Set after adding a widget, so it doesn't seem to have vanished when the apps leave no room for it. */
    private var tellIfNoRoom = false

    // The header changes height with the clock, alarm and so on, so this checks before each frame.
    // It draws again only after something moved, and gives up after a few tries rather than hold back frames.
    private val placement = ViewTreeObserver.OnPreDrawListener {
        val settled = !place() || placementTries >= 4
        placementTries = if (settled) 0 else placementTries + 1
        settled
    }

    /**
     * Puts the widgets below the header and the app list below the widgets. Returns whether anything moved.
     * Must only use sizes that don't depend on the outcome, or the layout would never settle.
     */
    private fun place(): Boolean {
        val home = binding ?: return false
        val scroller = scroller ?: return false
        val apps = home.homeAppsLayout
        val appsParams = apps.layoutParams as ViewGroup.MarginLayoutParams
        val scrollerParams = scroller.layoutParams as ViewGroup.MarginLayoutParams
        val gap = (GAP_DP * density).toInt()

        val top = home.mainView.top + home.homeHeader.bottom - home.mainLayout.paddingTop + gap

        // Leave room for the fullest page of apps
        val pages = prefs.homePagesNum.coerceAtLeast(1)
        val rows = (apps.childCount + pages - 1) / pages
        val rowHeight = rowHeight ?: tallestRow(apps).also { rowHeight = it }
        val appsHeight = rows * rowHeight + apps.paddingBottom
        val available = home.mainLayout.height - home.mainLayout.paddingTop - appsParams.bottomMargin
        val maxHeight = available - top - gap - appsHeight

        // The apps come first: without room for both, for example in landscape, they look as if there were no widgets
        val hasRoom = maxHeight >= MIN_AREA_DP * density
        if (hasRoom != scroller.isVisible) {
            home.mainLayout.withoutTransition { scroller.isVisible = hasRoom }
            if (!hasRoom) resetApps(home)
            return true
        }
        if (!hasRoom) {
            if (tellIfNoRoom) context.showLongToast(getLocalizedString(R.string.home_widgets_no_room))
            tellIfNoRoom = false
            return false
        }
        tellIfNoRoom = false

        val appsTop = top + minOf(scroller.content.height, maxHeight) + gap
        if (scrollerParams.topMargin == top && scroller.maxHeight == maxHeight &&
            appsParams.topMargin == appsTop && apps.paddingTop == 0
        ) return false

        scroller.maxHeight = maxHeight
        scroller.content.maxWidgetHeight = maxHeight
        scroller.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = top }
        apps.updatePadding(top = 0)
        apps.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = appsTop }
        return true
    }

    private fun tallestRow(apps: ViewGroup): Int =
        apps.children.maxOfOrNull { it.naturalHeight(apps.width - apps.paddingLeft - apps.paddingRight) } ?: 0

    /** Height the row wants, whatever space it currently has. */
    private fun View.naturalHeight(availableWidth: Int): Int {
        val margins = layoutParams as ViewGroup.MarginLayoutParams
        measure(
            View.MeasureSpec.makeMeasureSpec(availableWidth.coerceAtLeast(0), View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        )
        return measuredHeight + margins.topMargin + margins.bottomMargin
    }

    // ---- Menu ----

    private fun showMenu(spot: HomeWidgetView) {
        val content = scroller?.content ?: return
        val index = content.widgets.indexOf(spot)
        if (index == -1) return
        val widget = spot.current

        showItems {
            if (content.editing) item(R.string.widgets_stop_editing_widget) { stopEditing() }
            else item(R.string.widgets_edit_widget) { startEditing() }
            if (index > 0) item(R.string.home_widgets_move_up) { content.move(spot, -1) }
            if (index < content.widgets.lastIndex) item(R.string.home_widgets_move_down) { content.move(spot, 1) }
            if (widget.info?.canReconfigure() == true) {
                item(R.string.widgets_settings) {
                    if (host?.startConfigure(fragment.requireActivity(), widget.appWidgetId, REQUEST_RECONFIGURE) != true) {
                        context.showLongToast(getLocalizedString(R.string.home_widgets_unavailable))
                    }
                }
            }
            item(R.string.widgets_add_widget) { context.startActivity(Intent(context, AddWidgetActivity::class.java)) }
            item(R.string.home_widgets_stack) { showStackMenu(spot, widget) }
            item(R.string.home_widgets_hide) {
                prefs.homeWidgetsVisible = false
                syncJob?.cancel()
                tearDown()
                context.showLongToast(getLocalizedString(R.string.home_widgets_hidden))
            }
            item(R.string.widgets_remove) { remove(widget) }
        }
    }

    private fun showStackMenu(spot: HomeWidgetView, widget: HomeWidget) = showItems {
        val id = widget.appWidgetId
        val isStack = spot.widgets.size > 1
        item(if (isStack) R.string.home_widgets_stack_add else R.string.home_widgets_stack_create) {
            context.startActivity(AddWidgetActivity.stackingIntent(context, id))
        }
        if ((scroller?.content?.widgets?.size ?: 0) > 1) item(R.string.home_widgets_stack_onto) { showStackTargets(spot, widget) }
        if (isStack) {
            val index = spot.widgets.indexOf(widget)
            if (index > 0) item(R.string.home_widgets_stack_earlier) {
                rearrange(id) { WidgetStacks.moveInStack(it, id, -1) }
            }
            if (index < spot.widgets.lastIndex) item(R.string.home_widgets_stack_later) {
                rearrange(id) { WidgetStacks.moveInStack(it, id, 1) }
            }
            item(R.string.home_widgets_stack_take_out) { rearrange(id) { WidgetStacks.unstack(it, id) } }
        }
    }

    private fun showStackTargets(spot: HomeWidgetView, widget: HomeWidget) = showItems {
        scroller?.content?.widgets.orEmpty().filter { it !== spot }.forEach { target ->
            val targetId = target.current.appWidgetId
            item(target.widgets.joinToString { it.label }) {
                rearrange(widget.appWidgetId) { WidgetStacks.stackOnto(it, widget.appWidgetId, targetId) }
            }
        }
    }

    private class MenuItems(val add: (String, () -> Unit) -> Unit) {
        fun item(title: String, action: () -> Unit) = add(title, action)
        fun item(title: Int, action: () -> Unit) = add(getLocalizedString(title), action)
    }

    private fun showItems(build: MenuItems.() -> Unit) {
        val dialog = FontBottomSheetDialogLocked(context)
        val items = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 32, 32, 32)
        }
        MenuItems { title, action ->
            items.addView(FontAppCompatTextView(context).apply {
                text = title
                textSize = 16f
                setPadding(16, 32, 16, 32)
                setOnClickListener {
                    dialog.dismiss()
                    action()
                }
            })
        }.build()
        dialog.setContentView(ScrollView(context).apply { addView(items) })
        dialog.show()
        menu = dialog
    }

    private fun startEditing() {
        scroller?.content?.editing = true
        backCallback.isEnabled = true
        context.showLongToast(getLocalizedString(R.string.home_widgets_edit_hint))
    }

    private fun remove(widget: HomeWidget) {
        host?.deleteAppWidgetId(widget.appWidgetId)
        rearrange { widgets -> widgets.filter { it.appWidgetId != widget.appWidgetId } }
        HomeWidgetStore.remove(context, widget.appWidgetId)
    }

    private fun AppWidgetProviderInfo.canReconfigure() = configure != null &&
            widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0

    private companion object {
        const val TAG = "HomeWidgetsController"
        const val REQUEST_RECONFIGURE = 4201
        const val SIDE_MARGIN_DP = 20
        const val GAP_DP = 8

        /** Same as in fragment_home.xml. */
        const val APPS_TOP_PADDING_DP = 100

        /** With less room than this, the widgets aren't shown. */
        const val MIN_AREA_DP = 56
    }
}
