package com.asahi.shiori.di

import android.content.Context
import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.asahi.shiori.data.datastore.AndroidKeystoreCredentialStore
import com.asahi.shiori.data.local.ShioriDatabase
import com.asahi.shiori.data.local.dao.FavoriteDao
import com.asahi.shiori.data.local.dao.HistoryDao
import com.asahi.shiori.data.local.dao.PlaylistDao
import com.asahi.shiori.data.local.dao.QueueDao
import com.asahi.shiori.data.local.dao.TrackDao
import com.asahi.shiori.domain.port.CredentialStore
import com.asahi.shiori.lyrics.ai.AiTranslationCache
import com.asahi.shiori.lyrics.ai.AiTranslationService
import com.asahi.shiori.lyrics.ruby.RubyDictClient
import com.asahi.shiori.lyrics.ruby.RubyDictRepository
import com.asahi.shiori.playback.FilePlaybackSessionStore
import com.asahi.shiori.playback.SleepTimerManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File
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

    @Provides
    @Singleton
    fun provideCredentialStore(
        @ApplicationContext context: Context
    ): CredentialStore = AndroidKeystoreCredentialStore(context)
}

@Module
@InstallIn(SingletonComponent::class)
object SharedCoreServicesModule {

    @Provides
    @Singleton
    fun provideSleepTimerManager(): SleepTimerManager = SleepTimerManager(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
        clockMs = { SystemClock.elapsedRealtime() }
    )

    @Provides
    @Singleton
    fun providePlaybackSessionStore(
        @ApplicationContext context: Context
    ): FilePlaybackSessionStore = FilePlaybackSessionStore(
        File(context.filesDir, "playback_session.json")
    )

    @Provides
    @Singleton
    fun provideRubyDictClient(): RubyDictClient = RubyDictClient()

    @Provides
    @Singleton
    fun provideRubyDictRepository(
        @ApplicationContext context: Context,
        client: RubyDictClient,
        @IoDispatcher ioDispatcher: CoroutineDispatcher
    ): RubyDictRepository = RubyDictRepository(
        cacheRootDir = File(context.filesDir, "ruby_dict_cache"),
        client = client,
        ioDispatcher = ioDispatcher
    )

    @Provides
    @Singleton
    fun provideAiTranslationCache(
        @ApplicationContext context: Context
    ): AiTranslationCache = AiTranslationCache(
        cacheDirRoot = File(context.filesDir, "ai_translations")
    )

    @Provides
    @Singleton
    fun provideAiTranslationService(): AiTranslationService = AiTranslationService()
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
