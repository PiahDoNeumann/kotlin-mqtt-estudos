package br.senai.mqtt.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import br.senai.mqtt.data.local.AlertStore
import br.senai.mqtt.data.local.ChannelStore
import br.senai.mqtt.data.local.ConnectionStore
import br.senai.mqtt.data.local.DataStoreAlertStore
import br.senai.mqtt.data.local.DataStoreChannelStore
import br.senai.mqtt.data.local.DataStoreConnectionStore
import br.senai.mqtt.data.mqtt.HiveMqttGateway
import br.senai.mqtt.data.mqtt.MqttGateway
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import javax.inject.Qualifier
import javax.inject.Singleton

/** Escopo que vive o processo inteiro: trabalho que não pode morrer com uma tela. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object AppModule {
    // SupervisorJob: a falha de uma coroutine filha não cancela as outras.
    @Provides
    @Singleton
    @ApplicationScope
    fun applicationScope(): CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    @Provides
    @Singleton
    fun connectionDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create { context.preferencesDataStoreFile("connection") }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class BindingsModule {
    @Binds
    abstract fun connectionStore(impl: DataStoreConnectionStore): ConnectionStore

    @Binds
    abstract fun channelStore(impl: DataStoreChannelStore): ChannelStore

    @Binds
    abstract fun alertStore(impl: DataStoreAlertStore): AlertStore

    @Binds
    abstract fun mqttGateway(impl: HiveMqttGateway): MqttGateway
}
