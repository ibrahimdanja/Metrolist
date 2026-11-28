package com.cachemusic.app.di

import android.content.Context
import androidx.room.Room
import com.cachemusic.app.data.db.CacheMusicDao
import com.cachemusic.app.data.db.CacheMusicDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object CacheMusicModule {
    @Provides
    @Singleton
    fun provideDatabase(
        @ApplicationContext context: Context,
    ): CacheMusicDatabase =
        Room.databaseBuilder(
            context,
            CacheMusicDatabase::class.java,
            "cachemusic.db",
        ).build()

    @Provides
    @Singleton
    fun provideDao(database: CacheMusicDatabase): CacheMusicDao = database.dao()
}
