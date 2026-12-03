package br.senai.mqtt.data.session

import br.senai.mqtt.data.local.ConnectionStore
import br.senai.mqtt.data.local.StoredConnection
import br.senai.mqtt.data.mqtt.ConnectError
import br.senai.mqtt.data.mqtt.ConnectionParams
import br.senai.mqtt.data.mqtt.MqttGateway
import br.senai.mqtt.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

sealed interface SessionState {
    data object Loading : SessionState

    /**
     * [last]: última conexão bem-sucedida, para preencher a tela.
     * [retrying]: a reabertura falhou por falta de rede e continua sendo tentada.
     */
    data class Disconnected(
        val last: StoredConnection?,
        val retrying: Boolean = false,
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

        // Uma conexão por vez: duas com o mesmo clientId se derrubariam no broker.
        private val mutex = Mutex()
        private var autoConnect: Job? = null

        init {
            autoConnect =
                scope.launch {
                    val last = store.load()
                    val password = last?.password
                    // Reabre a sessão sozinho se o usuário não tinha saído.
                    if (last != null && password != null && store.wasSignedIn()) {
                        reopen(ConnectionParams(last.host, last.vhost, last.user, password), last)
                    } else {
                        _state.value = SessionState.Disconnected(last)
                    }
                }
        }

        /** Sem rede, mostra a tela de conexão e segue tentando; credencial recusada não se repete. */
        private suspend fun reopen(
            params: ConnectionParams,
            last: StoredConnection,
        ) {
            var wait = FIRST_RETRY_MS
            while (true) {
                val error = mutex.withLock { open(params) } ?: return
                val retrying = error == ConnectError.Unreachable
                _state.value = SessionState.Disconnected(last, retrying)
                if (!retrying) return
                delay(wait)
                wait = (wait * 2).coerceAtMost(MAX_RETRY_MS)
            }
        }

        /** null = sucesso; a raiz troca de tela sozinha ao ver [SessionState.Connected]. */
        suspend fun connect(params: ConnectionParams): ConnectError? {
            val clean = params.copy(host = params.host.trim(), vhost = params.vhost.trim(), user = params.user.trim())
            if (clean.host.isEmpty() || clean.vhost.isEmpty() || clean.user.isEmpty() || clean.password.isEmpty()) {
                return ConnectError.EmptyFields
            }
            return mutex.withLock {
                // O usuário assumiu: para de tentar sozinho. Com o lock, nenhuma tentativa está no meio.
                autoConnect?.cancel()
                // A tentativa automática pode ter conectado enquanto esperávamos.
                if (_state.value == SessionState.Connected) return@withLock null
                (_state.value as? SessionState.Disconnected)?.let { _state.value = it.copy(retrying = false) }
                open(clean)
            }
        }

        private suspend fun open(params: ConnectionParams): ConnectError? {
            gateway.connect(params, store.clientId())?.let { return it }
            store.save(params)
            store.setSignedIn(true)
            _state.value = SessionState.Connected
            return null
        }

        suspend fun disconnect() {
            runCatching { gateway.disconnect() }
            store.setSignedIn(false)
            _state.value = SessionState.Disconnected(store.load())
        }

        private companion object {
            const val FIRST_RETRY_MS = 5_000L
            const val MAX_RETRY_MS = 60_000L
        }
    }
