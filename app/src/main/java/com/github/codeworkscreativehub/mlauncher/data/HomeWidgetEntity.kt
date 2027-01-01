package com.github.codeworkscreativehub.mlauncher.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A widget shown above the home screen app list. */
@Entity(tableName = "home_widgets")
data class HomeWidgetEntity(
    @PrimaryKey val appWidgetId: Int,
    // Shared by the widgets of a stack
    val position: Int,
    // Width in layout columns and height in dp. 0 means "not sized yet, use the provider's default".
    val columns: Int,
    val heightDp: Int,
    val page: Int = 0,
    val stackIndex: Int = 0
)
