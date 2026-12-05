package com.subnexa.app.di

import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import com.subnexa.engine.whisper.WhisperEngine
import com.subnexa.engine.whisper.WhisperEngineImpl
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import javax.inject.Qualifier
import javax.inject.Singleton

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

/** Hilt has no ApplicationScope qualifier; define our own for the app CoroutineScope. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DownloadClient

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class UpdateDownloader

/** Application-wide providers shared by repositories, services and workers. */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Singleton
    @ApplicationScope
    fun provideApplicationScope(): CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Provides
    @Singleton
    @DownloadClient
    fun provideDownloadClient(): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(0, TimeUnit.MILLISECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    /** A second downloader so an app update never cancels a model download. */
    @Provides
    @Singleton
    @UpdateDownloader
    fun provideUpdateDownloader(
        @DownloadClient client: OkHttpClient,
        @IoDispatcher dispatcher: CoroutineDispatcher,
        @ApplicationScope scope: CoroutineScope
    ): com.subnexa.app.data.models.DownloadEngine =
        com.subnexa.app.data.models.DownloadEngine(client, dispatcher, scope)

    @Provides
    @Singleton
    fun provideWhisperEngine(): WhisperEngine = WhisperEngineImpl()
}
