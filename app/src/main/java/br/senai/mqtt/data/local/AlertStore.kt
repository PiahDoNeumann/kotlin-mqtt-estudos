package br.senai.mqtt.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import br.senai.mqtt.data.alert.AlertRule
import kotlinx.coroutines.flow.first
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import javax.inject.Inject

interface AlertStore {
    suspend fun load(): List<AlertRule>

    suspend fun save(rules: List<AlertRule>)
}

/** Regras em JSON numa chave só; texto ilegível vira lista vazia em vez de derrubar o app. */
class DataStoreAlertStore
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
    ) : AlertStore {
        override suspend fun load(): List<AlertRule> {
            val text = dataStore.data.first()[ALERTS] ?: return emptyList()
            return try {
                Json.decodeFromString<List<AlertRule>>(text)
            } catch (e: SerializationException) {
                emptyList()
            }
        }

        override suspend fun save(rules: List<AlertRule>) {
            dataStore.edit { it[ALERTS] = Json.encodeToString(rules) }
        }

        private companion object {
            val ALERTS = stringPreferencesKey("alerts")
        }
    }
