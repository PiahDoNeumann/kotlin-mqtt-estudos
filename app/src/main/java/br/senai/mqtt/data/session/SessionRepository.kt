package br.senai.mqtt.data.session

import br.senai.mqtt.data.local.ConnectionStore
import br.senai.mqtt.data.local.StoredConnection
import br.senai.mqtt.data.mqtt.ConnectError
import br.senai.mqtt.data.mqtt.ConnectionParams
import br.senai.mqtt.data.mqtt.MqttGateway
import br.senai.mqtt.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SessionState {
    data object Loading : SessionState

    /** [last]: última conexão bem-sucedida, para preencher a tela. */
    data class Disconnected(
        val last: StoredConnection?,
    ) : SessionState

    data object Connected : SessionState
}

@Singleton
class SessionRepository
    @Inject
    constructor(
        private val store: ConnectionStore,
        private val gateway: MqttGateway,
        @ApplicationScope scope: CoroutineScope,
    ) {
        private val _state = MutableStateFlow<SessionState>(SessionState.Loading)
        val state: StateFlow<SessionState> = _state.asStateFlow()

        init {
            scope.launch { _state.value = SessionState.Disconnected(store.load()) }
        }

        /** null = sucesso; a raiz troca de tela sozinha ao ver [SessionState.Connected]. */
        suspend fun connect(params: ConnectionParams): ConnectError? {
            val clean = params.copy(host = params.host.trim(), vhost = params.vhost.trim(), user = params.user.trim())
            if (clean.host.isEmpty() || clean.vhost.isEmpty() || clean.user.isEmpty() || clean.password.isEmpty()) {
                return ConnectError.EmptyFields
            }
            gateway.connect(clean, store.clientId())?.let { return it }
            store.save(clean)
            _state.value = SessionState.Connected
            return null
        }

        suspend fun disconnect() {
            runCatching { gateway.disconnect() }
            _state.value = SessionState.Disconnected(store.load())
        }
    }
