package com.example.socialbot.di

import android.content.Context
import androidx.room.Room
import com.example.socialbot.data.ActivityLogDao
import com.example.socialbot.data.AppDatabase
import com.example.socialbot.security.CredentialVault
import com.example.socialbot.security.KeystoreCredentialVault
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class VaultModule {
    @Binds @Singleton abstract fun bindVault(impl: KeystoreCredentialVault): CredentialVault
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton fun database(@ApplicationContext context: Context): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, "non_sensitive_activity.db").build()
    @Provides fun logDao(db: AppDatabase): ActivityLogDao = db.activityLogDao()
}
