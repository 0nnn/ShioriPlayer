package com.asahi.shiori.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.asahi.shiori.data.local.ShioriDatabase
import com.asahi.shiori.data.local.dao.FavoriteDao
import com.asahi.shiori.data.local.dao.HistoryDao
import com.asahi.shiori.data.local.dao.PlaylistDao
import com.asahi.shiori.data.local.dao.QueueDao
import com.asahi.shiori.data.local.dao.TrackDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

private val Context.flamingoSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "shiori_settings"
)

@Module
@InstallIn(SingletonComponent::class)
object DataStoreModule {

    @Provides
    @Singleton
    fun providePreferencesDataStore(
        @ApplicationContext context: Context
    ): DataStore<Preferences> = context.flamingoSettingsDataStore
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideShioriDatabase(
        @ApplicationContext context: Context
    ): ShioriDatabase {
        return Room.databaseBuilder(
            context,
            ShioriDatabase::class.java,
            "shiori.db"
        )
            .addMigrations(ShioriDatabase.MIGRATION_1_2)
            .fallbackToDestructiveMigration(dropAllTables = true)
            .build()
    }

    @Provides
    fun provideTrackDao(db: ShioriDatabase): TrackDao = db.trackDao()

    @Provides
    fun providePlaylistDao(db: ShioriDatabase): PlaylistDao = db.playlistDao()

    @Provides
    fun provideFavoriteDao(db: ShioriDatabase): FavoriteDao = db.favoriteDao()

    @Provides
    fun provideHistoryDao(db: ShioriDatabase): HistoryDao = db.historyDao()

    @Provides
    fun provideQueueDao(db: ShioriDatabase): QueueDao = db.queueDao()
}
