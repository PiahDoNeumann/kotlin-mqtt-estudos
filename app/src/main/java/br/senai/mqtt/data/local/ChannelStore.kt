package br.senai.mqtt.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/** Lista de canais assinados, na ordem em que o usuário criou. */
interface ChannelStore {
    suspend fun load(): List<String>

    suspend fun save(channels: List<String>)
}

class DataStoreChannelStore
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : ChannelStore {
        override suspend fun load(): List<String> =
            dataStore.data
                .first()[CHANNELS]
                ?.split(SEPARATOR)
                ?.filter { it.isNotEmpty() }
                .orEmpty()

        override suspend fun save(channels: List<String>) {
            dataStore.edit { it[CHANNELS] = channels.joinToString(SEPARATOR) }
        }

        private companion object {
            val CHANNELS = stringPreferencesKey("channels")
            const val SEPARATOR = "\n"
        }
    }
