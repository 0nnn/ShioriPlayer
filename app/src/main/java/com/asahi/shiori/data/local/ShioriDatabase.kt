package com.asahi.shiori.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.asahi.shiori.data.local.dao.FavoriteDao
import com.asahi.shiori.data.local.dao.HistoryDao
import com.asahi.shiori.data.local.dao.PlaylistDao
import com.asahi.shiori.data.local.dao.QueueDao
import com.asahi.shiori.data.local.dao.TrackDao
import com.asahi.shiori.data.local.entity.FavoriteEntity
import com.asahi.shiori.data.local.entity.HiddenFolderEntity
import com.asahi.shiori.data.local.entity.PlayHistoryEntity
import com.asahi.shiori.data.local.entity.PlaylistEntity
import com.asahi.shiori.data.local.entity.PlaylistTrackEntity
import com.asahi.shiori.data.local.entity.QueueItemEntity
import com.asahi.shiori.data.local.entity.TrackEntity

@Database(
    entities = [
        TrackEntity::class,
        HiddenFolderEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        FavoriteEntity::class,
        PlayHistoryEntity::class,
        QueueItemEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class ShioriDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun favoriteDao(): FavoriteDao
    abstract fun historyDao(): HistoryDao
    abstract fun queueDao(): QueueDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE tracks ADD COLUMN replayGainTrackGainDb REAL")
                db.execSQL("ALTER TABLE tracks ADD COLUMN replayGainTrackPeak REAL")
                db.execSQL("ALTER TABLE tracks ADD COLUMN replayGainAlbumGainDb REAL")
                db.execSQL("ALTER TABLE tracks ADD COLUMN replayGainAlbumPeak REAL")
                db.execSQL("ALTER TABLE tracks ADD COLUMN tagMetadataScanned INTEGER NOT NULL DEFAULT 0")
            }
        }
    }
}
