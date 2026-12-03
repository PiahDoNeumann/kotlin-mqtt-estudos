package br.senai.mqtt.ui.connect

import androidx.compose.foundation.text.input.TextFieldState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.senai.mqtt.BuildConfig
import br.senai.mqtt.data.mqtt.ConnectError
import br.senai.mqtt.data.mqtt.ConnectionParams
import br.senai.mqtt.data.session.SessionRepository
import br.senai.mqtt.data.session.SessionState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class ConnectUiState(
    val host: String,
    val vhost: String,
    val user: String,
    val isLoading: Boolean = false,
    val error: ConnectError? = null,
    val retrying: Boolean = false,
)

@HiltViewModel
class ConnectViewModel
    @Inject
    constructor(
        private val repository: SessionRepository,
    ) : ViewModel() {
        private val last = (repository.state.value as? SessionState.Disconnected)?.last

        private val _state =
            MutableStateFlow(
                ConnectUiState(
                    host = last?.host ?: BuildConfig.DEFAULT_HOST,
                    vhost = last?.vhost ?: BuildConfig.DEFAULT_VHOST,
                    user = last?.user ?: BuildConfig.DEFAULT_USER,
                ),
            )
        val state: StateFlow<ConnectUiState> = _state.asStateFlow()

        /** TextFieldState é a API de texto exigida pelo OutlinedSecureTextField. */
        val password = TextFieldState(last?.password.orEmpty())

        init {
            viewModelScope.launch {
                repository.state.collect { session ->
                    val retrying = (session as? SessionState.Disconnected)?.retrying == true
                    _state.update { it.copy(retrying = retrying) }
                }
            }
        }

        fun onHostChange(value: String) = _state.update { it.copy(host = value, error = null) }

        fun onVhostChange(value: String) = _state.update { it.copy(vhost = value, error = null) }

        fun onUserChange(value: String) = _state.update { it.copy(user = value, error = null) }

        /** No sucesso não há navegação aqui: o repositório muda para Connected e a raiz troca de tela. */
        fun onConnect() {
            val current = _state.value
            if (current.isLoading) return
            _state.update { it.copy(isLoading = true, error = null) }
            viewModelScope.launch {
                val error =
                    repository.connect(
                        ConnectionParams(current.host, current.vhost, current.user, password.text.toString()),
                    )
                _state.update { it.copy(isLoading = false, error = error) }
            }
        }
    }
