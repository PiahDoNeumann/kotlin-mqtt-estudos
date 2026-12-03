@file:OptIn(ExperimentalCoroutinesApi::class)

package br.senai.mqtt.data.session

import br.senai.mqtt.data.local.ConnectionStore
import br.senai.mqtt.data.local.StoredConnection
import br.senai.mqtt.data.mqtt.ConnectError
import br.senai.mqtt.data.mqtt.ConnectionParams
import br.senai.mqtt.data.mqtt.MqttGateway
import br.senai.mqtt.data.mqtt.MqttMessage
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private class RecordingGateway(
    private val result: ConnectError? = null,
) : MqttGateway {
    val clientIds = mutableListOf<String>()
    override val messages: Flow<MqttMessage> = emptyFlow()

    override suspend fun connect(
        params: ConnectionParams,
        clientId: String,
    ): ConnectError? {
        clientIds += clientId
        return result
    }

    override suspend fun disconnect() = Unit

    override suspend fun subscribe(filter: String) = Unit

    override suspend fun unsubscribe(filter: String) = Unit

    override suspend fun publish(
        topic: String,
        payload: String,
        retain: Boolean,
    ) = Unit
}

private class MemoryConnectionStore : ConnectionStore {
    var saved: ConnectionParams? = null
    private var id: String? = null
    private var created = 0

    override suspend fun load(): StoredConnection? =
        saved?.let { StoredConnection(it.host, it.vhost, it.user, it.password) }

    override suspend fun save(params: ConnectionParams) {
        saved = params
    }

    override suspend fun clientId(): String = id ?: "android-${++created}".also { id = it }
}

class SessionRepositoryTest {
    private val params = ConnectionParams(" host ", " vh ", " user ", "pw")

    private fun TestScope.repository(
        gateway: MqttGateway,
        store: ConnectionStore = MemoryConnectionStore(),
    ) = SessionRepository(store, gateway, backgroundScope)

    @Test
    fun connect_reusesSameClientIdEveryTime() =
        runTest(UnconfinedTestDispatcher()) {
            val gateway = RecordingGateway()
            val repository = repository(gateway)

            repository.connect(params)
            repository.disconnect()
            repository.connect(params)

            assertEquals(listOf("android-1", "android-1"), gateway.clientIds)
        }

    @Test
    fun connect_trimsFieldsSavesAndBecomesConnected() =
        runTest(UnconfinedTestDispatcher()) {
            val store = MemoryConnectionStore()
            val repository = repository(RecordingGateway(), store)

            assertNull(repository.connect(params))

            assertEquals(ConnectionParams("host", "vh", "user", "pw"), store.saved)
            assertEquals(SessionState.Connected, repository.state.value)
        }

    @Test
    fun connect_emptyField_failsWithoutTouchingBroker() =
        runTest(UnconfinedTestDispatcher()) {
            val gateway = RecordingGateway()
            val repository = repository(gateway)

            assertEquals(ConnectError.EmptyFields, repository.connect(params.copy(password = "")))
            assertEquals(emptyList<String>(), gateway.clientIds)
        }

    @Test
    fun connect_gatewayError_doesNotSaveOrConnect() =
        runTest(UnconfinedTestDispatcher()) {
            val store = MemoryConnectionStore()
            val repository = repository(RecordingGateway(ConnectError.InvalidCredentials), store)

            assertEquals(ConnectError.InvalidCredentials, repository.connect(params))

            assertNull(store.saved)
            assertEquals(SessionState.Disconnected(null), repository.state.value)
        }
}
