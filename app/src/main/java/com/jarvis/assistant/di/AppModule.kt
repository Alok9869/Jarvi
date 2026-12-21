package com.jarvis.assistant.di

import android.content.Context
import androidx.room.Room
import com.jarvis.assistant.data.db.JarvisDatabase
import com.jarvis.assistant.data.repo.AssistantBackendImpl
import com.jarvis.assistant.engine.AssistantBackend
import com.jarvis.assistant.engine.CommandExecutor
import com.jarvis.assistant.engine.IntentParser
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.time.Clock
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    @Provides @Singleton
    fun clock(): Clock = Clock.systemDefaultZone()

    @Provides @Singleton
    fun database(@ApplicationContext context: Context): JarvisDatabase =
        Room.databaseBuilder(context, JarvisDatabase::class.java, JarvisDatabase.NAME)
            .addMigrations(*JarvisDatabase.MIGRATIONS)
            .build()

    @Provides @Singleton
    fun parser(clock: Clock) = IntentParser(clock)

    @Provides @Singleton
    fun executor(backend: AssistantBackend, clock: Clock) = CommandExecutor(backend, clock)
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds abstract fun backend(impl: AssistantBackendImpl): AssistantBackend
}
