package com.stoky.kyy

import android.app.Application
import android.content.Context
import androidx.room.Room
import com.stoky.kyy.data.StokyDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@HiltAndroidApp
class StokyApplication : Application()

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides @Singleton
    fun database(@ApplicationContext context: Context): StokyDatabase =
        Room.databaseBuilder(context, StokyDatabase::class.java, "stoky.db")
            .addMigrations(StokyDatabase.MIGRATION_1_2, StokyDatabase.MIGRATION_2_3, StokyDatabase.MIGRATION_3_4).build()
}
