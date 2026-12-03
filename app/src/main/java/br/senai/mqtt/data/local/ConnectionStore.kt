package br.senai.mqtt.data.local

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import br.senai.mqtt.data.mqtt.ConnectionParams
import kotlinx.coroutines.flow.first
import java.util.UUID
import javax.inject.Inject

data class StoredConnection(
    val host: String,
    val vhost: String,
    val user: String,
    val password: String?,
)

/** Interface para os testes rodarem na JVM, sem Keystore/DataStore. */
interface ConnectionStore {
    suspend fun load(): StoredConnection?

    suspend fun save(params: ConnectionParams)

    /** Identificador MQTT desta instalação: criado na primeira vez e depois sempre o mesmo. */
    suspend fun clientId(): String

    /** true depois de conectar, false depois de "Sair": só reconecta sozinho quem não saiu de propósito. */
    suspend fun wasSignedIn(): Boolean

    suspend fun setSignedIn(value: Boolean)
}

/** Host, vhost e usuário em texto; a senha só criptografada. */
class DataStoreConnectionStore
    @Inject
    constructor(
        private val dataStore: DataStore<Preferences>,
        private val cipher: SecretCipher,
    ) : ConnectionStore {
        override suspend fun load(): StoredConnection? {
            val prefs = dataStore.data.first()
            val host = prefs[HOST] ?: return null
            return StoredConnection(
                host = host,
                vhost = prefs[VHOST].orEmpty(),
                user = prefs[USER].orEmpty(),
                password = prefs[PASSWORD]?.let(cipher::decrypt),
            )
        }

        override suspend fun save(params: ConnectionParams) {
            val encrypted = cipher.encrypt(params.password)
            dataStore.edit {
                it[HOST] = params.host
                it[VHOST] = params.vhost
                it[USER] = params.user
                it[PASSWORD] = encrypted
            }
        }

        override suspend fun clientId(): String {
            dataStore.data.first()[CLIENT_ID]?.let { return it }
            val created = "android-${UUID.randomUUID()}"
            // edit é atômico: se duas chamadas correrem juntas, as duas acabam com o mesmo valor.
            return dataStore.edit { it[CLIENT_ID] = it[CLIENT_ID] ?: created }[CLIENT_ID] ?: created
        }

        override suspend fun wasSignedIn(): Boolean = dataStore.data.first()[SIGNED_IN] ?: false

        override suspend fun setSignedIn(value: Boolean) {
            dataStore.edit { it[SIGNED_IN] = value }
        }

        private companion object {
            val SIGNED_IN = booleanPreferencesKey("signed_in")
            val CLIENT_ID = stringPreferencesKey("client_id")
            val HOST = stringPreferencesKey("host")
            val VHOST = stringPreferencesKey("vhost")
            val USER = stringPreferencesKey("user")
            val PASSWORD = stringPreferencesKey("password_encrypted")
        }
    }
