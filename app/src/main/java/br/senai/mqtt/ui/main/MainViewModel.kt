package br.senai.mqtt.ui.main

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import br.senai.mqtt.data.alert.AlertRepository
import br.senai.mqtt.data.alert.AlertRule
import br.senai.mqtt.data.channel.ChannelRepository
import br.senai.mqtt.data.channel.ReceivedMessage
import br.senai.mqtt.data.session.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class MainUiState(
    val channels: List<String> = emptyList(),
    val messages: List<ReceivedMessage> = emptyList(),
    val config: Map<String, String> = emptyMap(),
    /** A última ação (assinar, remover, salvar config) falhou. */
    val failed: Boolean = false,
    val online: Boolean = false,
    /** Epoch em milissegundos da última mensagem recebida nesta execução. */
    val lastMessageAt: Long? = null,
    val alerts: List<AlertRule> = emptyList(),
)

@HiltViewModel
class MainViewModel
    @Inject
    constructor(
        private val channels: ChannelRepository,
        private val alerts: AlertRepository,
        private val session: SessionRepository,
    ) : ViewModel() {
        private val failed = MutableStateFlow(false)

        val state: StateFlow<MainUiState> =
            combine(
                combine(channels.channels, channels.messages, channels.config, failed) { c, m, cfg, f ->
                    MainUiState(channels = c, messages = m, config = cfg, failed = f)
                },
                channels.online,
                channels.lastMessageAt,
                alerts.rules,
            ) { base, online, last, rules -> base.copy(online = online, lastMessageAt = last, alerts = rules) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), MainUiState())

        fun addChannel(filter: String) = run { channels.addChannel(filter) }

        fun removeChannel(filter: String) = run { channels.removeChannel(filter) }

        fun setConfig(
            key: String,
            value: String,
        ) = run { channels.setConfig(key, value) }

        fun clearConfig(key: String) = run { channels.clearConfig(key) }

        fun setAlert(rule: AlertRule) {
            viewModelScope.launch { alerts.set(rule) }
        }

        fun removeAlert(sensor: String) {
            viewModelScope.launch { alerts.remove(sensor) }
        }

        fun disconnect() {
            viewModelScope.launch { session.disconnect() }
        }

        private fun run(action: suspend () -> Boolean) {
            viewModelScope.launch { failed.update { !action() } }
        }

        private companion object {
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }
