package com.archnote.core.data

import android.content.Context
import com.archnote.core.common.Clock
import com.archnote.core.common.DefaultDispatcher
import com.archnote.core.common.IoDispatcher
import com.archnote.core.common.MainDispatcher
import com.archnote.core.common.SystemClock
import com.archnote.core.domain.AppClipboardStore
import com.archnote.core.domain.BackupRepository
import com.archnote.core.domain.CacheMaintenanceRepository
import com.archnote.core.domain.MediaRepository
import com.archnote.core.domain.NotebookRepository
import com.archnote.core.domain.OpenTabRepository
import com.archnote.core.domain.PageClipboardStore
import com.archnote.core.domain.PageRepository
import com.archnote.core.domain.PdfRepository
import com.archnote.core.domain.PenSlotRepository
import com.archnote.core.domain.SearchRepository
import com.archnote.core.domain.SettingsRepository
import com.archnote.core.ink.AppTextureBitmapStore
import com.archnote.core.ink.BrushRegistry
import com.archnote.core.ink.DisplayInkMapper
import com.archnote.core.ink.ImageBitmapCache
import com.archnote.core.ink.PdfPageRenderer
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataBindingsModule {
    @Binds
    @Singleton
    abstract fun bindNotebookRepository(impl: NotebookRepositoryImpl): NotebookRepository

    @Binds
    @Singleton
    abstract fun bindPageRepository(impl: PageRepositoryImpl): PageRepository

    @Binds
    @Singleton
    abstract fun bindPenSlotRepository(impl: PenSlotRepositoryImpl): PenSlotRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(impl: SettingsRepositoryImpl): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindMediaRepository(impl: MediaRepositoryImpl): MediaRepository

    @Binds
    @Singleton
    abstract fun bindClipboardStore(impl: AppClipboardStoreImpl): AppClipboardStore

    @Binds
    @Singleton
    abstract fun bindPageClipboardStore(impl: PageClipboardStoreImpl): PageClipboardStore

    @Binds
    @Singleton
    abstract fun bindOpenTabRepository(impl: OpenTabRepositoryImpl): OpenTabRepository

    @Binds
    @Singleton
    abstract fun bindBackupRepository(impl: BackupRepositoryImpl): BackupRepository

    @Binds
    @Singleton
    abstract fun bindPdfRepository(impl: PdfRepositoryImpl): PdfRepository

    @Binds
    @Singleton
    abstract fun bindSearchRepository(impl: SearchIndexEngine): SearchRepository

    @Binds
    @Singleton
    abstract fun bindCacheMaintenanceRepository(impl: CacheMaintenanceRepositoryImpl): CacheMaintenanceRepository
}

@Module
@InstallIn(SingletonComponent::class)
object CoreProvidesModule {
    @Provides
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @DefaultDispatcher
    fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @Provides
    @MainDispatcher
    fun provideMainDispatcher(): CoroutineDispatcher = Dispatchers.Main

    @Provides
    @Singleton
    fun provideClock(): Clock = SystemClock

    @Provides
    @Singleton
    fun provideTextureStore(@ApplicationContext context: Context): AppTextureBitmapStore =
        AppTextureBitmapStore(context)

    @Provides
    @Singleton
    fun provideBrushRegistry(
        @ApplicationContext context: Context,
        textureStore: AppTextureBitmapStore,
    ): BrushRegistry = BrushRegistry(context, textureStore)

    @Provides
    @Singleton
    fun provideDisplayInkMapper(): DisplayInkMapper = DisplayInkMapper()

    @Provides
    @Singleton
    fun provideImageBitmapCache(): ImageBitmapCache = ImageBitmapCache()

    @Provides
    @Singleton
    fun providePdfPageRenderer(): PdfPageRenderer = PdfPageRenderer()
}
