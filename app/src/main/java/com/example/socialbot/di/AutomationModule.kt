package com.example.socialbot.di

import com.example.socialbot.accessibility.AccessibilityAdapter
import com.example.socialbot.accessibility.AndroidAccessibilityAdapter
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class AccessibilityModule {
    @Binds abstract fun bindAccessibilityAdapter(impl: AndroidAccessibilityAdapter): AccessibilityAdapter
}

@Module
@InstallIn(SingletonComponent::class)
object AdapterModule {
    @Provides @Singleton fun androidAdapter() = AndroidAccessibilityAdapter()
}
