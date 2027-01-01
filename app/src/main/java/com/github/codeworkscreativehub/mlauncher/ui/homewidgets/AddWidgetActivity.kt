package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Bundle
import android.os.UserHandle
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SearchView
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.github.codeworkscreativehub.common.AppLogger
import com.github.codeworkscreativehub.common.getLocalizedString
import com.github.codeworkscreativehub.common.showShortToast
import com.github.codeworkscreativehub.mlauncher.R
import com.github.codeworkscreativehub.mlauncher.data.Prefs
import com.github.codeworkscreativehub.mlauncher.databinding.ActivityAddWidgetBinding
import com.github.codeworkscreativehub.mlauncher.helper.getHexForOpacity
import com.github.codeworkscreativehub.mlauncher.helper.utils.SystemBarObserver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Lists the installed widgets and adds the chosen one to the home screen:
 * reserve an ID, get permission to use the widget, let it be set up, then save it.
 */
class AddWidgetActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var binding: ActivityAddWidgetBinding
    private val manager by lazy { AppWidgetManager.getInstance(this) }
    private val host by lazy { HomeWidgetHost(this) }

    /** Every app with its widgets, or null until they are loaded. */
    private var apps: List<Pair<WidgetRow.App, List<WidgetRow.Option>>>? = null

    /** Reserved for the widget being added. Given back unless the widget ends up saved. */
    private var pendingId = AppWidgetManager.INVALID_APPWIDGET_ID

    private val bindPermission = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (pendingId == AppWidgetManager.INVALID_APPWIDGET_ID) return@registerForActivityResult
        if (it.resultCode == RESULT_OK) configure() else discardPending()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        pendingId = savedInstanceState?.getInt(KEY_PENDING_ID) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        enableEdgeToEdge()
        lifecycle.addObserver(SystemBarObserver(prefs))

        binding = ActivityAddWidgetBinding.inflate(layoutInflater)
        setContentView(binding.root)
        binding.root.setBackgroundColor(getHexForOpacity(prefs))
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime()
            )
            view.updatePadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        binding.title.text = getLocalizedString(R.string.widgets_select_widget)
        binding.title.setTextColor(prefs.appColor)
        binding.empty.setTextColor(prefs.appColor)
        binding.widgetList.layoutManager = LinearLayoutManager(this)

        val adapter = WidgetOptionsAdapter(prefs.appColor, lifecycleScope, ::add)
        setUpSearch(adapter)

        lifecycleScope.launch {
            if (savedInstanceState == null) releaseUnusedIds()
            apps = withContext(Dispatchers.IO) { loadApps() }
            adapter.submitList(matchingRows())
            binding.widgetList.adapter = adapter
        }
    }

    private fun setUpSearch(adapter: WidgetOptionsAdapter) {
        val search = binding.search.root
        search.queryHint = getLocalizedString(R.string.widgets_search)
        search.findViewById<TextView>(androidx.appcompat.R.id.search_src_text).apply {
            setTextColor(prefs.appColor)
            setHintTextColor(ColorUtils.setAlphaComponent(prefs.appColor, 160))
        }
        search.setOnQueryTextListener(object : SearchView.OnQueryTextListener {
            override fun onQueryTextSubmit(query: String?) = false // Just closes the keyboard

            override fun onQueryTextChange(newText: String?): Boolean {
                if (apps != null) adapter.submitList(matchingRows()) { binding.widgetList.scrollToPosition(0) }
                return true
            }
        })
    }

    /** The rows for the current search. Also shows or hides the message for an empty list. */
    private fun matchingRows(): List<WidgetRow> {
        val query = binding.search.root.query.toString()
        val rows = apps.orEmpty().flatMap { (app, options) ->
            val matches = WidgetSearch.matches(query, app.name.toString(), options) { it.name }
            if (matches.isEmpty()) emptyList() else listOf(app) + matches
        }
        binding.empty.text = getLocalizedString(if (apps.isNullOrEmpty()) R.string.home_widgets_none else R.string.widgets_no_match)
        binding.empty.isVisible = rows.isEmpty()
        return rows
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_PENDING_ID, pendingId)
    }

    override fun onDestroy() {
        if (isFinishing) discardPending()
        super.onDestroy()
    }

    /** IDs can be left over when the launcher is killed halfway through adding a widget. */
    private suspend fun releaseUnusedIds() {
        try {
            val saved = HomeWidgetStore.getAll(this).map { it.appWidgetId }
            (host.knownIds().orEmpty() - saved.toSet()).forEach(host::deleteAppWidgetId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLogger.e(TAG, "Could not release unused widget IDs", e)
        }
    }

    private fun loadApps(): List<Pair<WidgetRow.App, List<WidgetRow.Option>>> {
        val launcherApps = getSystemService(LauncherApps::class.java)
        // Includes the work profile, whose widgets are listed under a badged app name and icon
        return launcherApps.profiles
            .flatMap { profile -> providersFor(profile).groupBy { it.provider.packageName }.map { Triple(profile, it.key, it.value) } }
            .map { (profile, packageName, providers) ->
                val app = try {
                    val info = launcherApps.getApplicationInfo(packageName, 0, profile)
                    WidgetRow.App(
                        packageManager.getUserBadgedLabel(info.loadLabel(packageManager), profile),
                        packageManager.getUserBadgedIcon(info.loadIcon(packageManager), profile)
                    )
                } catch (e: Exception) {
                    AppLogger.e(TAG, "No app info for $packageName", e)
                    WidgetRow.App(packageName, null)
                }
                val options = providers.map { WidgetRow.Option(it.loadLabel(packageManager).orEmpty(), it) }
                app to options.sortedBy { it.name.lowercase() }
            }
            .sortedBy { (app, _) -> app.name.toString().lowercase() }
    }

    private fun providersFor(profile: UserHandle): List<AppWidgetProviderInfo> = try {
        manager.getInstalledProvidersForProfile(profile).filter {
            it.widgetCategory and AppWidgetProviderInfo.WIDGET_CATEGORY_HOME_SCREEN != 0 &&
                    it.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER == 0
        }
    } catch (e: Exception) {
        AppLogger.e(TAG, "Could not list widgets", e)
        emptyList()
    }

    // ---- Adding ----

    private fun add(info: AppWidgetProviderInfo) {
        // A second tap while the first widget is still being set up
        if (pendingId != AppWidgetManager.INVALID_APPWIDGET_ID) return
        try {
            pendingId = host.allocateAppWidgetId()
            if (manager.bindAppWidgetIdIfAllowed(pendingId, info.profile, info.provider, null)) {
                configure()
            } else {
                bindPermission.launch(
                    Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, pendingId)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.profile)
                )
            }
        } catch (e: Exception) {
            AppLogger.e(TAG, "Could not add ${info.provider}", e)
            fail()
        }
    }

    private fun configure() {
        val info = manager.getAppWidgetInfo(pendingId)
        when {
            info == null -> fail()
            !info.needsConfiguration() -> finishAdding()
            !host.startConfigure(this, pendingId, REQUEST_CONFIGURE) -> fail()
        }
    }

    private fun AppWidgetProviderInfo.needsConfiguration(): Boolean {
        if (configure == null) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        // The widget works without setup, and it can be configured later
        val optional = AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL or
                AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
        return widgetFeatures and optional != optional
    }

    // The host starts the setup screen itself, so its result can't go through the activity result API
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_CONFIGURE || pendingId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        if (resultCode == Activity.RESULT_OK) finishAdding() else discardPending()
    }

    private fun finishAdding() {
        val placement = intent.getStringExtra(EXTRA_PLACEMENT)?.let(WidgetPlacement::valueOf) ?: WidgetPlacement.SAME_PAGE
        val anchorId = intent.getIntExtra(EXTRA_ANCHOR_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        HomeWidgetStore.add(this, pendingId, placement, anchorId)
        pendingId = AppWidgetManager.INVALID_APPWIDGET_ID
        prefs.homeWidgetsVisible = true
        finish()
    }

    private fun fail() {
        discardPending()
        showShortToast(getLocalizedString(R.string.home_widgets_add_failed))
    }

    private fun discardPending() {
        if (pendingId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        host.deleteAppWidgetId(pendingId)
        pendingId = AppWidgetManager.INVALID_APPWIDGET_ID
    }

    companion object {
        private const val TAG = "AddWidgetActivity"
        private const val KEY_PENDING_ID = "pendingId"
        private const val REQUEST_CONFIGURE = 4200
        private const val EXTRA_PLACEMENT = "placement"
        private const val EXTRA_ANCHOR_ID = "anchorId"

        /** Adds the widget relative to [anchorId]. Started without this, it goes to the first page. */
        fun intent(context: Context, placement: WidgetPlacement, anchorId: Int): Intent =
            Intent(context, AddWidgetActivity::class.java)
                .putExtra(EXTRA_PLACEMENT, placement.name)
                .putExtra(EXTRA_ANCHOR_ID, anchorId)
    }
}
