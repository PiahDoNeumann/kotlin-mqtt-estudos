package br.senai.mqtt.data.mqtt

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

data class ConnectionParams(
    val host: String,
    val vhost: String,
    val user: String,
    val password: String,
)

data class MqttMessage(
    val topic: String,
    val payload: String,
)

enum class ConnectError { EmptyFields, InvalidCredentials, Unreachable }

/** Fronteira com a biblioteca MQTT: os testes usam uma implementação falsa, sem rede. */
interface MqttGateway {
    /** Mensagens recebidas em qualquer assinatura, inclusive as que o broker guardou com o app offline. */
    val messages: Flow<MqttMessage>

    /** true com a conexão aberta; cai para false quando a rede some e volta sozinho na reconexão. */
    val connected: StateFlow<Boolean>

    /**
     * null = conectado. [clientId] fixo por instalação: com ele o broker reconhece o app e entrega
     * o que guardou enquanto estava desconectado (sessão persistente).
     */
    suspend fun connect(
        params: ConnectionParams,
        clientId: String,
    ): ConnectError?

    suspend fun disconnect()

    suspend fun subscribe(filter: String)

    suspend fun unsubscribe(filter: String)

    suspend fun publish(
        topic: String,
        payload: String,
        retain: Boolean,
    )
}
