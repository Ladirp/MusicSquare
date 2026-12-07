package cz.musicsquare.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [TrackEntity::class], version = 3, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao

    companion object {
        /** Přidá sloupce pro žánr. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN genre TEXT")
                db.execSQL("ALTER TABLE tracks ADD COLUMN genreSource INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Přidá sloupce pro další čtverce; stávající výsledky analýzy zůstanou zachované. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN featuresVersion INTEGER NOT NULL DEFAULT 1")
                for (col in listOf("hardnessRaw", "complexityRaw", "characterX", "complexityX")) {
                    db.execSQL("ALTER TABLE tracks ADD COLUMN $col REAL NOT NULL DEFAULT 0")
                }
            }
        }

        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "musicsquare.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .fallbackToDestructiveMigration()
                .build()
    }
}
