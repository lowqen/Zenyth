package dev.gomoku.zenyth.data.database.di

import dev.gomoku.zenyth.data.database.DatabaseRepositoryImpl
import dev.gomoku.zenyth.data.prefs.DbPrefsStore
import dev.gomoku.zenyth.domain.repository.DatabaseRepository
import dev.gomoku.zenyth.domain.repository.DbPreferences
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DatabaseModule {

    @Binds
    @Singleton
    abstract fun bindDatabaseRepository(impl: DatabaseRepositoryImpl): DatabaseRepository

    @Binds
    @Singleton
    abstract fun bindDbPreferences(impl: DbPrefsStore): DbPreferences
}
