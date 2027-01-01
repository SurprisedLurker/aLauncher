package com.github.codeworkscreativehub.mlauncher.ui.homewidgets

import android.content.Context
import com.github.codeworkscreativehub.common.AppLogger
import com.github.codeworkscreativehub.mlauncher.data.HomeWidgetEntity
import com.github.codeworkscreativehub.mlauncher.data.database.HomeWidgetDao
import com.github.codeworkscreativehub.mlauncher.data.database.WidgetDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Saved home screen widgets. All access runs on a single background thread, so a read always sees the
 * writes queued before it. Writes outlive the screen that started them.
 */
object HomeWidgetStore {

    private const val TAG = "HomeWidgetStore"

    private val dispatcher = Dispatchers.IO.limitedParallelism(1)
    private val writeScope = CoroutineScope(SupervisorJob() + dispatcher)

    suspend fun getAll(context: Context): List<HomeWidgetEntity> {
        val appContext = context.applicationContext
        return withContext(dispatcher) { dao(appContext).getAll() }
    }

    /** Its size is filled in the first time it is laid out. */
    fun add(context: Context, appWidgetId: Int, placement: WidgetPlacement, anchorId: Int?) = write(context) { dao ->
        dao.insertAll(WidgetPages.add(dao.getAll(), appWidgetId, placement, anchorId))
    }

    fun save(context: Context, widgets: List<HomeWidgetEntity>) = write(context) { it.insertAll(widgets) }

    fun remove(context: Context, appWidgetId: Int) = write(context) { it.deleteById(appWidgetId) }

    private fun write(context: Context, block: (HomeWidgetDao) -> Unit) {
        val appContext = context.applicationContext
        writeScope.launch {
            try {
                block(dao(appContext))
            } catch (e: Exception) {
                AppLogger.e(TAG, "Saving home widgets failed", e)
            }
        }
    }

    private fun dao(appContext: Context) = WidgetDatabase.getDatabase(appContext).homeWidgetDao()
}
