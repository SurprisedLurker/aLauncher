package com.github.codeworkscreativehub.mlauncher.data.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.github.codeworkscreativehub.mlauncher.data.HomeWidgetEntity

/** Blocking on purpose: HomeWidgetStore runs every call on one background thread to keep them in order. */
@Dao
interface HomeWidgetDao {

    @Query("SELECT * FROM home_widgets ORDER BY position, appWidgetId")
    fun getAll(): List<HomeWidgetEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAll(widgets: List<HomeWidgetEntity>)

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM home_widgets")
    fun nextPosition(): Int

    @Query("DELETE FROM home_widgets WHERE appWidgetId = :id")
    fun deleteById(id: Int)
}
