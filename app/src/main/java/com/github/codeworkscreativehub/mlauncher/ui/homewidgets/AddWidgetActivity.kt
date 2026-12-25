package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Build
import android.os.Bundle
import android.os.UserHandle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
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
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            view.updatePadding(bars.left, bars.top, bars.right, bars.bottom)
            insets
        }
        binding.title.text = getLocalizedString(R.string.widgets_select_widget)
        binding.title.setTextColor(prefs.appColor)
        binding.empty.text = getLocalizedString(R.string.home_widgets_none)
        binding.empty.setTextColor(prefs.appColor)
        binding.widgetList.layoutManager = LinearLayoutManager(this)

        lifecycleScope.launch {
            if (savedInstanceState == null) releaseUnusedIds()
            val rows = withContext(Dispatchers.IO) { loadRows() }
            binding.empty.isVisible = rows.isEmpty()
            binding.widgetList.adapter = WidgetOptionsAdapter(rows, prefs.appColor, lifecycleScope, ::add)
        }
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

    private fun loadRows(): List<WidgetRow> {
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
            .flatMap { (app, options) -> listOf(app) + options }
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
        HomeWidgetStore.add(this, pendingId)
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

    private companion object {
        const val TAG = "AddWidgetActivity"
        const val KEY_PENDING_ID = "pendingId"
        const val REQUEST_CONFIGURE = 4200
    }
}
