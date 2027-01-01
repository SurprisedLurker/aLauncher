package com.github.codeworkscreativehub.mlauncher.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.github.codeworkscreativehub.mlauncher.data.HomeWidgetEntity
import com.github.codeworkscreativehub.mlauncher.data.SavedWidgetEntity

@Database(entities = [SavedWidgetEntity::class, HomeWidgetEntity::class], version = 4)
abstract class WidgetDatabase : RoomDatabase() {
    abstract fun widgetDao(): WidgetDao
    abstract fun homeWidgetDao(): HomeWidgetDao

    companion object {
        @Volatile
        private var INSTANCE: WidgetDatabase? = null

        // Keeps existing saved widgets; the new column defaults to empty
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE widgets ADD COLUMN providerPackage TEXT NOT NULL DEFAULT ''")
            }
        }

        // Adds the home screen widgets; widgets on the widget page are untouched
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `home_widgets` (`appWidgetId` INTEGER NOT NULL, " +
                            "`position` INTEGER NOT NULL, `columns` INTEGER NOT NULL, `heightDp` INTEGER NOT NULL, " +
                            "PRIMARY KEY(`appWidgetId`))"
                )
            }
        }

        // Adds pages and stacks; existing widgets stay unstacked on the first page
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE home_widgets ADD COLUMN page INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE home_widgets ADD COLUMN stackIndex INTEGER NOT NULL DEFAULT 0")
            }
        }

        fun getDatabase(context: Context): WidgetDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    WidgetDatabase::class.java,
                    "widget_database"
                ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).build()
                INSTANCE = instance
                instance
            }
        }
    }
}
