package br.senai.mqtt.data.mqtt

import android.util.Log
import com.hivemq.client.mqtt.MqttClient
import com.hivemq.client.mqtt.MqttGlobalPublishFilter
import com.hivemq.client.mqtt.datatypes.MqttQos
import com.hivemq.client.mqtt.mqtt3.Mqtt3AsyncClient
import com.hivemq.client.mqtt.mqtt3.exceptions.Mqtt3ConnAckException
import com.hivemq.client.mqtt.mqtt3.lifecycle.Mqtt3ClientDisconnectedContext
import com.hivemq.client.mqtt.mqtt3.message.connect.Mqtt3Connect
import com.hivemq.client.mqtt.mqtt3.message.connect.connack.Mqtt3ConnAckReturnCode
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.future.await
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class HiveMqttGateway
    @Inject
    constructor() : MqttGateway {
        // Sem limite: ao reconectar o broker pode despejar milhares de mensagens guardadas de uma vez.
        private val _messages = Channel<MqttMessage>(Channel.UNLIMITED)
        override val messages: Flow<MqttMessage> = _messages.receiveAsFlow()

        private val _connected = MutableStateFlow(false)
        override val connected: StateFlow<Boolean> = _connected.asStateFlow()

        @Volatile
        private var client: Mqtt3AsyncClient? = null

        override suspend fun connect(
            params: ConnectionParams,
            clientId: String,
        ): ConnectError? {
            val connectedOnce = AtomicBoolean(false)
            val connectMessage =
                Mqtt3Connect
                    .builder()
                    // Sessão persistente: o broker guarda as mensagens (QoS 1) enquanto o app está offline.
                    .cleanSession(false)
                    .simpleAuth()
                    // CloudAMQP (plano shared): o usuário MQTT é "vhost:usuario".
                    .username("${params.vhost}:${params.user}")
                    .password(params.password.toByteArray())
                    .applySimpleAuth()
                    .build()
            val newClient =
                MqttClient
                    .builder()
                    .useMqttVersion3()
                    .identifier(clientId)
                    .serverHost(params.host)
                    .serverPort(TLS_PORT)
                    .sslWithDefaultConfig()
                    .automaticReconnectWithDefaultConfig()
                    .addConnectedListener {
                        connectedOnce.set(true)
                        _connected.value = true
                    }.addDisconnectedListener { context ->
                        _connected.value = false
                        Log.w(TAG, "Desconectado (${context.source})", context.cause)
                        // Com reconexão automática, a primeira tentativa que falha ficaria repetindo para
                        // sempre e o connect() nunca terminaria: cancela e devolve o erro à tela.
                        if (!connectedOnce.get()) {
                            context.reconnector.reconnect(false)
                        } else {
                            // A reconexão automática NÃO repete o CONNECT original: sem isto ela vai sem
                            // usuário/senha (broker recusa) e com sessão limpa (perde assinaturas e fila).
                            (context as Mqtt3ClientDisconnectedContext).reconnector.connect(connectMessage)
                        }
                    }.buildAsync()
            newClient.publishes(MqttGlobalPublishFilter.ALL) {
                _messages.trySend(MqttMessage(it.topic.toString(), String(it.payloadAsBytes)))
            }
            return try {
                newClient.connect(connectMessage).await()
                client = newClient
                null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Mqtt3ConnAckException) {
                when (e.mqttMessage.returnCode) {
                    Mqtt3ConnAckReturnCode.BAD_USER_NAME_OR_PASSWORD,
                    Mqtt3ConnAckReturnCode.NOT_AUTHORIZED,
                    -> ConnectError.InvalidCredentials
                    else -> ConnectError.Unreachable
                }
            } catch (e: Exception) {
                ConnectError.Unreachable
            }
        }

        override suspend fun disconnect() {
            client?.disconnect()?.await()
            client = null
        }

        override suspend fun subscribe(filter: String) {
            requireClient()
                .subscribeWith()
                .topicFilter(filter)
                .qos(MqttQos.AT_LEAST_ONCE)
                .send()
                .await()
        }

        override suspend fun unsubscribe(filter: String) {
            requireClient()
                .unsubscribeWith()
                .topicFilter(filter)
                .send()
                .await()
        }

        override suspend fun publish(
            topic: String,
            payload: String,
            retain: Boolean,
        ) {
            requireClient()
                .publishWith()
                .topic(topic)
                .payload(payload.toByteArray())
                .qos(MqttQos.AT_LEAST_ONCE)
                .retain(retain)
                .send()
                .await()
        }

        private fun requireClient(): Mqtt3AsyncClient = checkNotNull(client) { "MQTT desconectado" }

        private companion object {
            const val TLS_PORT = 8883
            const val TAG = "HiveMqttGateway"
        }
    }
