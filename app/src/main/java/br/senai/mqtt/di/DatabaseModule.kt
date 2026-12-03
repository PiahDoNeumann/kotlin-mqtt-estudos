package br.senai.mqtt.di

import android.content.Context
import androidx.room3.Room
import androidx.sqlite.driver.AndroidSQLiteDriver
import br.senai.mqtt.data.local.db.MessageDao
import br.senai.mqtt.data.local.db.MqttDatabase
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun database(
        @ApplicationContext context: Context,
    ): MqttDatabase =
        Room
            .databaseBuilder<MqttDatabase>(context, context.getDatabasePath("mqtt.db").absolutePath)
            // Room 3 exige um driver. Este usa o SQLite do sistema (nada nativo extra no APK).
            .setDriver(AndroidSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.IO)
            .build()

    @Provides
    fun messageDao(database: MqttDatabase): MessageDao = database.messageDao()
}
