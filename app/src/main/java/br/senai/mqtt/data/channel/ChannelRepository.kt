package br.senai.mqtt.data.channel

import br.senai.mqtt.data.local.ChannelStore
import br.senai.mqtt.data.local.db.MessageDao
import br.senai.mqtt.data.local.db.MessageEntity
import br.senai.mqtt.data.mqtt.Leitura
import br.senai.mqtt.data.mqtt.MqttGateway
import br.senai.mqtt.data.mqtt.MqttMessage
import br.senai.mqtt.data.mqtt.parseLeitura
import br.senai.mqtt.data.session.SessionRepository
import br.senai.mqtt.data.session.SessionState
import br.senai.mqtt.di.ApplicationScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

/** [leitura] é null quando o payload não é o JSON esperado; a tela mostra o texto cru. */
data class ReceivedMessage(
    val topic: String,
    val payload: String,
    val leitura: Leitura?,
)

/**
 * Canais = tópicos assinados (em MQTT o tópico passa a existir no primeiro uso).
 * Configurações = mensagens retained em `config/<chave>`: o broker guarda e entrega ao assinar.
 */
@Singleton
class ChannelRepository
    @Inject
    constructor(
        private val gateway: MqttGateway,
        private val store: ChannelStore,
        private val messageDao: MessageDao,
        session: SessionRepository,
        @ApplicationScope scope: CoroutineScope,
    ) {
        private val _channels = MutableStateFlow<List<String>>(emptyList())
        val channels: StateFlow<List<String>> = _channels.asStateFlow()

        /** Histórico gravado no aparelho: as [MAX_MESSAGES] mais recentes, da mais nova para a mais antiga. */
        val messages: Flow<List<ReceivedMessage>> =
            messageDao.observeLatest(MAX_MESSAGES).map { rows ->
                rows.map { ReceivedMessage(it.topic, it.payload, parseLeitura(it.payload)) }
            }

        /** Estado da conexão com o broker, para a barra do app. */
        val online: StateFlow<Boolean> = gateway.connected

        private val _lastMessageAt = MutableStateFlow<Long?>(null)

        /** Quando chegou a última mensagem (não config) nesta execução do app; null se ainda nenhuma. */
        val lastMessageAt: StateFlow<Long?> = _lastMessageAt.asStateFlow()

        private val _config = MutableStateFlow<Map<String, String>>(emptyMap())
        val config: StateFlow<Map<String, String>> = _config.asStateFlow()

        /**
         * Só mensagens novas (não configs): alimenta as notificações do serviço em segundo plano.
         * DROP_OLDEST: numa rajada (mensagens guardadas pelo broker) perdem-se as mais antigas, não a última.
         */
        private val _incoming =
            MutableSharedFlow<ReceivedMessage>(
                extraBufferCapacity = INCOMING_BUFFER,
                onBufferOverflow = BufferOverflow.DROP_OLDEST,
            )
        val incoming: SharedFlow<ReceivedMessage> = _incoming.asSharedFlow()

        init {
            scope.launch { gateway.messages.collect(::onMessage) }
            scope.launch {
                session.state.collect { state ->
                    if (state is SessionState.Connected) {
                        attempt { gateway.subscribe("$CONFIG_PREFIX#") }
                        // Canais salvos ficam na lista mesmo se assinar falhar agora: não se perdem do disco.
                        val saved = store.load()
                        _channels.value = saved
                        saved.forEach { filter -> attempt { gateway.subscribe(filter) } }
                    } else {
                        // As mensagens ficam: o histórico sobrevive a "Sair" e ao fechar o app.
                        _channels.value = emptyList()
                        _config.value = emptyMap()
                    }
                }
            }
        }

        suspend fun addChannel(filter: String): Boolean {
            val clean = filter.trim()
            if (clean.isEmpty() || clean in _channels.value) return false
            if (!attempt { gateway.subscribe(clean) }) return false
            _channels.update { it + clean }
            store.save(_channels.value)
            return true
        }

        suspend fun removeChannel(filter: String): Boolean {
            if (!attempt { gateway.unsubscribe(filter) }) return false
            _channels.update { it - filter }
            store.save(_channels.value)
            return true
        }

        suspend fun setConfig(
            key: String,
            value: String,
        ): Boolean = attempt { gateway.publish("$CONFIG_PREFIX${key.trim()}", value, retain = true) }

        /** Payload vazio + retain apaga a mensagem retained no broker. */
        suspend fun clearConfig(key: String): Boolean =
            attempt { gateway.publish("$CONFIG_PREFIX$key", "", retain = true) }

        private suspend fun onMessage(message: MqttMessage) {
            if (message.topic.startsWith(CONFIG_PREFIX)) {
                val key = message.topic.removePrefix(CONFIG_PREFIX)
                _config.update { if (message.payload.isEmpty()) it - key else it + (key to message.payload) }
            } else {
                // Gravar é sequencial: a ordem de chegada vira a ordem do id. Falha de disco não derruba o app.
                attempt {
                    messageDao.insert(MessageEntity(topic = message.topic, payload = message.payload))
                    messageDao.trimTo(MAX_MESSAGES)
                }
                _lastMessageAt.value = System.currentTimeMillis()
                _incoming.tryEmit(ReceivedMessage(message.topic, message.payload, parseLeitura(message.payload)))
            }
        }

        private suspend fun attempt(block: suspend () -> Unit): Boolean =
            try {
                block()
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }

        private companion object {
            const val CONFIG_PREFIX = "config/"
            const val MAX_MESSAGES = 1000
            const val INCOMING_BUFFER = 16
        }
    }
