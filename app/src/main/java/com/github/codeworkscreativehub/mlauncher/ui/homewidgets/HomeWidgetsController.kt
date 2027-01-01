package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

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
        scroller?.pages?.forEach { it.align = align }
    }

    /** Goes to the next (1) or previous (-1) widget page. */
    fun turnPage(direction: Int) {
        scroller?.takeIf { it.isVisible }?.content?.turn(direction)
    }

    fun stopEditing() {
        backCallback.isEnabled = false
        scroller?.editing = false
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
            val saved = try {
                HomeWidgetStore.getAll(context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLogger.e(TAG, "Loading home widgets failed", e)
                return@launch
            }
            // The order on screen may be newer than the saved one while the user is arranging
            if (scroller?.editing != true) show(saved)
        }
    }

    /** [reveal] is a widget to bring to the front after the user moved it. Newly added ones are revealed anyway. */
    private fun show(saved: List<HomeWidgetEntity>, reveal: Int? = null) {
        if (saved.isEmpty()) {
            tearDown()
            return
        }
        val host = host ?: HomeWidgetHost(context, onWidgetsChanged = ::sync).also { host = it }
        val knownIds = host.knownIds()
        val (known, gone) = saved.partition { knownIds == null || it.appWidgetId in knownIds }
        // The system deleted these widgets, for example because their app was uninstalled
        gone.forEach { HomeWidgetStore.remove(context, it.appWidgetId) }
        if (known.isEmpty()) {
            tearDown()
            return
        }
        val scroller = scroller ?: HomeWidgetsScrollView(context).also {
            it.onEmptyTap = ::stopEditing
            scroller = it
            addToHome(it)
        }

        val currentSpots = scroller.widgets.flatMap { spot -> spot.widgets.map { it.appWidgetId to spot } }.toMap()
        val currentWidgets = scroller.widgets.flatMap { it.widgets }.associateBy { it.appWidgetId }
        val added = known.lastOrNull { it.columns == 0 && it.appWidgetId !in currentWidgets }?.appWidgetId
        if (added != null) tellIfNoRoom = true
        val front = reveal ?: added

        val groups = WidgetPages.group(known)
        val usedSpots = mutableSetOf<HomeWidgetView>()
        val spots = groups.map { page ->
            page.map { stack ->
                val spot = stack.firstNotNullOfOrNull { widget -> currentSpots[widget.appWidgetId]?.takeIf { it !in usedSpots } }
                    ?: createSpot()
                usedSpots += spot
                val widgets = stack.map { widgetFor(it.appWidgetId, host, currentWidgets[it.appWidgetId]) }
                spot.setWidgets(stack, widgets, stack.indexOfFirst { it.appWidgetId == front }.takeIf { it >= 0 })
                spot
            }
        }
        val currentPages = scroller.pages
        val pages = spots.mapIndexed { index, page ->
            (currentPages.getOrNull(index) ?: createPage()).apply { setWidgets(page) }
        }
        val frontPage = groups.indexOfFirst { page -> page.any { stack -> stack.any { it.appWidgetId == front } } }
        scroller.content.setPages(pages, frontPage.takeIf { it >= 0 })
        scroller.editing = scroller.editing // For pages that are new
        if (front != null && pages.size > maxOf(1, currentPages.size) && !prefs.hasWidgetPageGesture) {
            context.showLongToast(getLocalizedString(R.string.home_widgets_page_gesture_hint))
        }
        host.startListening()
    }

    private fun widgetFor(id: Int, host: HomeWidgetHost, current: HomeWidget?): HomeWidget {
        val info = manager.getAppWidgetInfo(id)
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

    private fun createPage() = HomeWidgetsLayout(context).also {
        it.align = align
        it.onChanged = ::save
        it.onWidgetTapped = ::showMenu
    }

    /** The widgets as they are on screen, which can be newer than what is saved. */
    private fun onScreen() =
        WidgetPages.flatten(scroller?.pages.orEmpty().map { page -> page.widgets.map { it.toEntities() } })

    private fun save() = HomeWidgetStore.save(context, onScreen())

    private fun rearrange(reveal: Int? = null, change: (List<HomeWidgetEntity>) -> List<HomeWidgetEntity>) {
        val widgets = change(onScreen())
        HomeWidgetStore.save(context, widgets)
        show(widgets, reveal)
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
        scroller.viewTreeObserver.addOnPreDrawListener(placement)
    }

    private fun removeFromHome() {
        val home = binding ?: return
        val scroller = scroller ?: return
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
        val rowHeight = apps.children.maxOfOrNull { it.naturalHeight(apps.width - apps.paddingLeft - apps.paddingRight) } ?: 0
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

        scroller.pages.forEach { it.maxWidgetHeight = maxHeight }
        val appsTop = top + minOf(scroller.content.height, maxHeight) + gap
        if (scrollerParams.topMargin == top && scroller.maxHeight == maxHeight &&
            appsParams.topMargin == appsTop && apps.paddingTop == 0
        ) return false

        scroller.maxHeight = maxHeight
        scroller.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = top }
        apps.updatePadding(top = 0)
        apps.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin = appsTop }
        return true
    }

    /** Height the row wants, whatever space it currently has. Repeated calls are answered from the view's cache. */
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
        val scroller = scroller ?: return
        val page = scroller.pages.find { spot in it.widgets } ?: return
        val index = page.widgets.indexOf(spot)
        val widget = spot.current

        showItems {
            if (scroller.editing) item(R.string.widgets_stop_editing_widget) { stopEditing() }
            else item(R.string.widgets_edit_widget) { startEditing() }
            if (index > 0) item(R.string.home_widgets_move_up) { page.move(spot, -1) }
            if (index < page.widgets.lastIndex) item(R.string.home_widgets_move_down) { page.move(spot, 1) }
            if (widget.info?.canReconfigure() == true) {
                item(R.string.widgets_settings) {
                    if (host?.startConfigure(fragment.requireActivity(), widget.appWidgetId, REQUEST_RECONFIGURE) != true) {
                        context.showLongToast(getLocalizedString(R.string.home_widgets_unavailable))
                    }
                }
            }
            item(R.string.widgets_add_widget) { addWidget(WidgetPlacement.SAME_PAGE, widget) }
            item(R.string.home_widgets_stack) { showStackMenu(spot, widget) }
            item(R.string.home_widgets_pages) { showPagesMenu(page, widget) }
            item(R.string.home_widgets_hide) {
                prefs.homeWidgetsVisible = false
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
            addWidget(WidgetPlacement.SAME_STACK, widget)
        }
        if ((scroller?.widgets?.size ?: 0) > 1) item(R.string.home_widgets_stack_onto) { showStackTargets(spot, widget) }
        if (isStack) {
            val index = spot.widgets.indexOf(widget)
            if (index > 0) item(R.string.home_widgets_stack_earlier) {
                rearrange(id) { WidgetPages.moveInStack(it, id, -1) }
            }
            if (index < spot.widgets.lastIndex) item(R.string.home_widgets_stack_later) {
                rearrange(id) { WidgetPages.moveInStack(it, id, 1) }
            }
            item(R.string.home_widgets_stack_take_out) { rearrange(id) { WidgetPages.unstack(it, id) } }
        }
    }

    private fun showStackTargets(spot: HomeWidgetView, widget: HomeWidget) = showItems {
        val pages = scroller?.pages.orEmpty()
        pages.forEachIndexed { pageIndex, page ->
            page.widgets.filter { it !== spot }.forEach { target ->
                val name = target.widgets.joinToString { it.label }
                val targetId = target.current.appWidgetId
                item(if (pages.size > 1) getLocalizedString(R.string.home_widgets_on_page, name, pageIndex + 1) else name) {
                    rearrange(widget.appWidgetId) { WidgetPages.stackOnto(it, widget.appWidgetId, targetId) }
                }
            }
        }
    }

    private fun showPagesMenu(page: HomeWidgetsLayout, widget: HomeWidget) = showItems {
        val id = widget.appWidgetId
        val pages = scroller?.pages.orEmpty()
        item(R.string.home_widgets_page_add) { addWidget(WidgetPlacement.NEW_PAGE, widget) }
        pages.forEachIndexed { index, other ->
            if (other !== page) item(getLocalizedString(R.string.home_widgets_page_move, index + 1)) {
                rearrange(id) { WidgetPages.moveToPage(it, id, index) }
            }
        }
        if (page.widgets.size > 1) item(R.string.home_widgets_page_move_new) {
            rearrange(id) { WidgetPages.moveToPage(it, id, pages.size) }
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

    private fun addWidget(placement: WidgetPlacement, anchor: HomeWidget) =
        context.startActivity(AddWidgetActivity.intent(context, placement, anchor.appWidgetId))

    private fun startEditing() {
        scroller?.editing = true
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
