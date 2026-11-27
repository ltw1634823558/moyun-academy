package com.moyun.academy.di

import android.content.Context
import androidx.room.Room
import com.moyun.academy.core.data.room.MoyunDatabase
import com.moyun.academy.core.data.room.dao.DeckDao
import com.moyun.academy.core.data.room.dao.GameDao
import com.moyun.academy.core.data.room.dao.LearningDao
import com.moyun.academy.core.data.room.dao.ScholarDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/** 数据库依赖图（P1-2）。 */
@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides @Singleton
    fun provideDatabase(@ApplicationContext context: Context): MoyunDatabase =
        MoyunDatabase.get(context)

    @Provides fun provideLearningDao(db: MoyunDatabase): LearningDao = db.learningDao()
    @Provides fun provideGameDao(db: MoyunDatabase): GameDao = db.gameDao()
    @Provides fun provideScholarDao(db: MoyunDatabase): ScholarDao = db.scholarDao()
    @Provides fun provideDeckDao(db: MoyunDatabase): DeckDao = db.deckDao()
}
