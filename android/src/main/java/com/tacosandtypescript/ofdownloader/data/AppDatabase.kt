package com.tacosandtypescript.ofdownloader.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [DownloadJobEntity::class, MediaFileEntity::class, CachedCreatorEntity::class, CachedMediaEntity::class],
    version = 6,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun jobs(): JobDao
    abstract fun media(): MediaDao
    abstract fun cache(): CacheDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "of_downloader.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build()

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `media_files` ADD COLUMN `quality` TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `media_files` ADD COLUMN `favorite` INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cached_media` ADD COLUMN `isNew` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cached_media` ADD COLUMN `firstSeenAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `cached_media` ADD COLUMN `failedAt` INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `cached_creators` ADD COLUMN `oldestPostMs` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Añade el caché de creadores y medios sin tocar descargas ni galería. */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `cached_creators` (`id` INTEGER NOT NULL, `username` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, `avatarUrl` TEXT NOT NULL, `about` TEXT NOT NULL, " +
                        "`postsCount` INTEGER NOT NULL, `photosCount` INTEGER NOT NULL, `videosCount` INTEGER NOT NULL, " +
                        "`syncedAt` INTEGER NOT NULL, `newestPostMs` INTEGER NOT NULL, PRIMARY KEY(`id`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_creators_username` ON `cached_creators` (`username`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `cached_media` (`creatorId` INTEGER NOT NULL, `mediaId` INTEGER NOT NULL, " +
                        "`postId` INTEGER NOT NULL, `kind` TEXT NOT NULL, `thumbUrl` TEXT, `available` INTEGER NOT NULL, " +
                        "`durationMs` INTEGER NOT NULL, `publishedAt` INTEGER NOT NULL, `postText` TEXT NOT NULL, " +
                        "PRIMARY KEY(`creatorId`, `mediaId`))",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cached_media_creatorId` ON `cached_media` (`creatorId`)")
            }
        }
    }
}
