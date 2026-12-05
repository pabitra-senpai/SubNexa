package com.subnexa.app.di

import android.content.Context
import androidx.room.Room
import com.subnexa.app.data.db.CueDao
import com.subnexa.app.data.db.ProjectDao
import com.subnexa.app.data.db.SubNexaDatabase
import com.subnexa.app.data.media.AudioDecoder
import com.subnexa.app.data.media.AudioSource
import com.subnexa.app.data.media.AndroidVideoAccessChecker
import com.subnexa.app.data.media.AndroidVideoMetadataReader
import com.subnexa.app.data.media.AndroidSubtitleFileReader
import com.subnexa.app.data.media.MediaThumbnailer
import com.subnexa.app.data.media.MediaExtractorTrackScanner
import com.subnexa.app.data.media.SubtitleFileReader
import com.subnexa.app.data.media.ThumbnailSource
import com.subnexa.app.data.media.TrackScanner
import com.subnexa.app.data.media.WaveformExtractor
import com.subnexa.app.data.media.WaveformSource
import com.subnexa.app.data.media.VideoMetadataReader
import com.subnexa.app.data.repo.CueRepository
import com.subnexa.app.data.repo.CueRepositoryImpl
import com.subnexa.app.data.repo.DefaultStyleProvider
import com.subnexa.app.data.repo.ProjectRepository
import com.subnexa.app.data.repo.ProjectRepositoryImpl
import com.subnexa.app.data.repo.SettingsDefaultStyleProvider
import com.subnexa.app.data.repo.VideoAccessChecker
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** Database, DAO and repository bindings. */
@Module(includes = [DataBindings::class])
@InstallIn(SingletonComponent::class)
object DataModule {
    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): SubNexaDatabase =
        Room.databaseBuilder(context, SubNexaDatabase::class.java, SubNexaDatabase.DATABASE_NAME)
            .addMigrations(*SubNexaDatabase.ALL_MIGRATIONS)
            .build()

    @Provides
    fun provideProjectDao(database: SubNexaDatabase): ProjectDao = database.projectDao()

    @Provides
    fun provideCueDao(database: SubNexaDatabase): CueDao = database.cueDao()
}

/** Interface-to-implementation bindings. */
@Module
@InstallIn(SingletonComponent::class)
abstract class DataBindings {
    @Binds
    @Singleton
    abstract fun bindAudioSource(impl: AudioDecoder): AudioSource

    @Binds
    @Singleton
    abstract fun bindThumbnailSource(impl: MediaThumbnailer): ThumbnailSource

    @Binds
    @Singleton
    abstract fun bindVideoMetadata(impl: AndroidVideoMetadataReader): VideoMetadataReader

    @Binds
    @Singleton
    abstract fun bindVideoAccess(impl: AndroidVideoAccessChecker): VideoAccessChecker

    @Binds
    @Singleton
    abstract fun bindSubtitleFileReader(impl: AndroidSubtitleFileReader): SubtitleFileReader

    @Binds
    @Singleton
    abstract fun bindWaveformSource(impl: WaveformExtractor): WaveformSource

    @Binds
    @Singleton
    abstract fun bindTrackScanner(impl: MediaExtractorTrackScanner): TrackScanner

    @Binds
    @Singleton
    abstract fun bindProjectRepository(impl: ProjectRepositoryImpl): ProjectRepository

    @Binds
    @Singleton
    abstract fun bindCueRepository(impl: CueRepositoryImpl): CueRepository

    @Binds
    @Singleton
    abstract fun bindDefaultStyle(impl: SettingsDefaultStyleProvider): DefaultStyleProvider
}
