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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

private class RecordingGateway(
    var result: ConnectError? = null,
) : MqttGateway {
    val clientIds = mutableListOf<String>()
    override val messages: Flow<MqttMessage> = emptyFlow()
    override val connected = MutableStateFlow(true)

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
    var signedIn = false
    private var id: String? = null
    private var created = 0

    override suspend fun load(): StoredConnection? =
        saved?.let { StoredConnection(it.host, it.vhost, it.user, it.password) }

    override suspend fun save(params: ConnectionParams) {
        saved = params
    }

    override suspend fun clientId(): String = id ?: "android-${++created}".also { id = it }

    override suspend fun wasSignedIn(): Boolean = signedIn

    override suspend fun setSignedIn(value: Boolean) {
        signedIn = value
    }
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

    @Test
    fun start_reconnectsByItselfWhenUserHadNotSignedOut() =
        runTest(UnconfinedTestDispatcher()) {
            val gateway = RecordingGateway()
            val store = MemoryConnectionStore().apply { saved = ConnectionParams("h", "v", "u", "pw") }
            store.signedIn = true

            val repository = repository(gateway, store)

            assertEquals(SessionState.Connected, repository.state.value)
            assertEquals(1, gateway.clientIds.size)
        }

    @Test
    fun start_afterSignOut_staysOnConnectScreen() =
        runTest(UnconfinedTestDispatcher()) {
            val gateway = RecordingGateway()
            val store = MemoryConnectionStore().apply { saved = ConnectionParams("h", "v", "u", "pw") }
            val first = repository(gateway, store)
            first.connect(params)
            first.disconnect()

            val restarted = repository(gateway, store)

            assertEquals(SessionState.Disconnected(StoredConnection("host", "vh", "user", "pw")), restarted.state.value)
            assertEquals(1, gateway.clientIds.size) // só a conexão manual; a reabertura não tentou
        }

    @Test
    fun start_whenAutoConnectFails_fallsBackToConnectScreenWithLastValues() =
        runTest(UnconfinedTestDispatcher()) {
            val store = MemoryConnectionStore().apply { saved = ConnectionParams("h", "v", "u", "pw") }
            store.signedIn = true

            val repository = repository(RecordingGateway(ConnectError.Unreachable), store)

            assertEquals(
                SessionState.Disconnected(StoredConnection("h", "v", "u", "pw"), retrying = true),
                repository.state.value,
            )
        }

    @Test
    fun start_withoutSavedConnection_staysOnConnectScreen() =
        runTest(UnconfinedTestDispatcher()) {
            val repository = repository(RecordingGateway())
            assertEquals(SessionState.Disconnected(null), repository.state.value)
        }

    private fun offlineStore() =
        MemoryConnectionStore().apply {
            saved = ConnectionParams("h", "v", "u", "pw")
            signedIn = true
        }

    @Test
    fun start_withoutNetwork_connectsWhenItComesBack() =
        runTest(UnconfinedTestDispatcher()) {
            val gateway = RecordingGateway(ConnectError.Unreachable)
            val repository = repository(gateway, offlineStore())

            gateway.result = null
            advanceTimeBy(5_001)

            assertEquals(SessionState.Connected, repository.state.value)
            assertEquals(2, gateway.clientIds.size)
        }

    @Test
    fun retry_waitsLongerEachTimeUpToOneMinute() =
        runTest(UnconfinedTestDispatcher()) {
            val gateway = RecordingGateway(ConnectError.Unreachable)
            repository(gateway, offlineStore())

            // tentativas em 0, 5, 15, 35, 75, 135 e 195 s
            advanceTimeBy(195_001)

            assertEquals(7, gateway.clientIds.size)
        }

    @Test
    fun retry_stopsWhenBrokerRefusesCredentials() =
        runTest(UnconfinedTestDispatcher()) {
            val gateway = RecordingGateway(ConnectError.Unreachable)
            val repository = repository(gateway, offlineStore())

            gateway.result = ConnectError.InvalidCredentials
            advanceTimeBy(600_000)

            assertEquals(2, gateway.clientIds.size)
            assertEquals(
                SessionState.Disconnected(StoredConnection("h", "v", "u", "pw")),
                repository.state.value,
            )
        }

    @Test
    fun retry_stopsWhenUserConnectsByHand() =
        runTest(UnconfinedTestDispatcher()) {
            val gateway = RecordingGateway(ConnectError.Unreachable)
            val repository = repository(gateway, offlineStore())

            repository.connect(params)
            advanceTimeBy(600_000)

            assertEquals(2, gateway.clientIds.size)
            assertEquals(
                SessionState.Disconnected(StoredConnection("h", "v", "u", "pw")),
                repository.state.value,
            )
        }
}
