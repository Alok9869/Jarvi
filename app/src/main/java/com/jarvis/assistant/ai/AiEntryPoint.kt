package com.jarvis.assistant.ai

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Access to the AI singletons from places Hilt can't inject (receivers, instrumented tests). */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AiEntryPoint {
    fun aiSettings(): AiSettingsRepository
    fun models(): ModelManager
    fun engine(): LlmEngine
}
