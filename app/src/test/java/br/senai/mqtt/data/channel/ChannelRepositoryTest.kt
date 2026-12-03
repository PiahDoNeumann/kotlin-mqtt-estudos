@file:OptIn(ExperimentalCoroutinesApi::class)

package br.senai.mqtt.data.channel

import br.senai.mqtt.data.local.ChannelStore
import br.senai.mqtt.data.local.db.MessageDao
import br.senai.mqtt.data.local.db.MessageEntity
import br.senai.mqtt.data.mqtt.ConnectError
import br.senai.mqtt.data.mqtt.ConnectionParams
import br.senai.mqtt.data.mqtt.Leitura
import br.senai.mqtt.data.mqtt.MqttGateway
import br.senai.mqtt.data.mqtt.MqttMessage
import br.senai.mqtt.data.session.SessionRepository
import br.senai.mqtt.data.session.SessionState
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class FakeGateway : MqttGateway {
    override val messages = MutableSharedFlow<MqttMessage>(extraBufferCapacity = 16)
    override val connected = MutableStateFlow(true)
    val subscribed = mutableListOf<String>()
    val published = mutableListOf<Triple<String, String, Boolean>>()
    var failing = false

    override suspend fun connect(
        params: ConnectionParams,
        clientId: String,
    ): ConnectError? = null

    override suspend fun disconnect() = Unit

    override suspend fun subscribe(filter: String) {
        check(!failing)
        subscribed += filter
    }

    override suspend fun unsubscribe(filter: String) {
        check(!failing)
        subscribed -= filter
    }

    override suspend fun publish(
        topic: String,
        payload: String,
        retain: Boolean,
    ) {
        check(!failing)
        published += Triple(topic, payload, retain)
    }
}

private class FakeChannelStore(
    var saved: List<String> = emptyList(),
) : ChannelStore {
    override suspend fun load(): List<String> = saved

    override suspend fun save(channels: List<String>) {
        saved = channels
    }
}

/** Banco em memória com o mesmo contrato do Room: ids crescentes, mais recente primeiro. */
private class FakeMessageDao : MessageDao {
    private val rows = MutableStateFlow<List<MessageEntity>>(emptyList())
    private var nextId = 1L
    var failing = false

    override fun observeLatest(limit: Int): Flow<List<MessageEntity>> =
        rows.map { list -> list.sortedByDescending { it.id }.take(limit) }

    override suspend fun insert(message: MessageEntity) {
        check(!failing)
        rows.value += message.copy(id = nextId++)
    }

    override suspend fun trimTo(keep: Int) {
        rows.value = rows.value.sortedByDescending { it.id }.take(keep)
    }
}

class ChannelRepositoryTest {
    private val gateway = FakeGateway()
    private val store = FakeChannelStore()
    private val messageDao = FakeMessageDao()
    private val sessionState = MutableStateFlow<SessionState>(SessionState.Connected)
    private val session = mockk<SessionRepository> { every { state } returns sessionState }

    private fun TestScope.repository() = ChannelRepository(gateway, store, messageDao, session, backgroundScope)

    @Test
    fun connected_restoresSavedChannelsAndSubscribes() =
        runTest(UnconfinedTestDispatcher()) {
            store.saved = listOf("senai/a", "senai/b")
            val repository = repository()

            assertEquals(listOf("senai/a", "senai/b"), repository.channels.value)
            assertEquals(listOf("config/#", "senai/a", "senai/b"), gateway.subscribed)
        }

    @Test
    fun connected_whenSubscribeFails_keepsSavedChannels() =
        runTest(UnconfinedTestDispatcher()) {
            store.saved = listOf("senai/a")
            gateway.failing = true
            val repository = repository()

            assertEquals(listOf("senai/a"), repository.channels.value)
            assertEquals(listOf("senai/a"), store.saved)
        }

    @Test
    fun addAndRemoveChannel_persist() =
        runTest(UnconfinedTestDispatcher()) {
            val repository = repository()

            repository.addChannel("senai/a")
            repository.addChannel("senai/b")
            assertEquals(listOf("senai/a", "senai/b"), store.saved)

            repository.removeChannel("senai/a")
            assertEquals(listOf("senai/b"), store.saved)
        }

    @Test
    fun disconnected_keepsSavedChannelsOnDisk() =
        runTest(UnconfinedTestDispatcher()) {
            val repository = repository()
            repository.addChannel("senai/a")

            sessionState.value = SessionState.Disconnected(null)

            assertTrue(repository.channels.value.isEmpty())
            assertEquals(listOf("senai/a"), store.saved)
        }

    @Test
    fun incoming_emitsMessagesButNotConfig() =
        runTest(UnconfinedTestDispatcher()) {
            val repository = repository()
            val received = mutableListOf<ReceivedMessage>()
            backgroundScope.launch { repository.incoming.collect { received += it } }

            gateway.messages.emit(MqttMessage("config/modo", "teste"))
            gateway.messages.emit(MqttMessage("senai/a", "oi"))

            assertEquals(listOf("senai/a"), received.map { it.topic })
        }

    @Test
    fun connected_subscribesToConfigTopics() =
        runTest(UnconfinedTestDispatcher()) {
            repository()
            assertEquals(listOf("config/#"), gateway.subscribed)
        }

    @Test
    fun configMessage_addsAndEmptyPayloadRemoves() =
        runTest(UnconfinedTestDispatcher()) {
            val repository = repository()

            gateway.messages.emit(MqttMessage("config/modo", "teste"))
            assertEquals(mapOf("modo" to "teste"), repository.config.value)

            gateway.messages.emit(MqttMessage("config/modo", ""))
            assertTrue(repository.config.value.isEmpty())
        }

    @Test
    fun otherMessage_isParsedAndKeptNewestFirst() =
        runTest(UnconfinedTestDispatcher()) {
            val repository = repository()

            gateway.messages.emit(MqttMessage("senai/a", """{"sensor":"t1","valor":2.5}"""))
            gateway.messages.emit(MqttMessage("senai/b", "texto"))

            val messages = repository.messages.first()
            assertEquals(listOf("senai/b", "senai/a"), messages.map { it.topic })
            assertEquals(null, messages[0].leitura)
            assertEquals(Leitura("t1", 2.5), messages[1].leitura)
        }

    @Test
    fun addChannel_subscribesOnceAndRejectsBlankOrDuplicate() =
        runTest(UnconfinedTestDispatcher()) {
            val repository = repository()

            assertTrue(repository.addChannel(" senai/# "))
            assertFalse(repository.addChannel("senai/#"))
            assertFalse(repository.addChannel("  "))

            assertEquals(listOf("senai/#"), repository.channels.value)
            assertEquals(listOf("config/#", "senai/#"), gateway.subscribed)
        }

    @Test
    fun addChannel_whenGatewayFails_doesNotListChannel() =
        runTest(UnconfinedTestDispatcher()) {
            val repository = repository()
            gateway.failing = true

            assertFalse(repository.addChannel("senai/#"))
            assertTrue(repository.channels.value.isEmpty())
        }

    @Test
    fun setAndClearConfig_publishRetained() =
        runTest(UnconfinedTestDispatcher()) {
            val repository = repository()

            repository.setConfig("modo", "teste")
            repository.clearConfig("modo")

            assertEquals(
                listOf(Triple("config/modo", "teste", true), Triple("config/modo", "", true)),
                gateway.published,
            )
        }

    @Test
    fun disconnected_clearsEverything() =
        runTest(UnconfinedTestDispatcher()) {
            val repository = repository()
            repository.addChannel("senai/#")
            gateway.messages.emit(MqttMessage("config/modo", "teste"))

            sessionState.value = SessionState.Disconnected(null)

            assertTrue(repository.channels.value.isEmpty())
            assertTrue(repository.config.value.isEmpty())
        }

    @Test
    fun messages_areCappedAt1000KeepingTheNewest() =
        runTest(UnconfinedTestDispatcher()) {
            val repository = repository()
            repeat(1005) { gateway.messages.emit(MqttMessage("senai/x", "$it")) }

            val messages = repository.messages.first()
            assertEquals(1000, messages.size)
            assertEquals("1004", messages.first().payload)
            assertEquals("5", messages.last().payload)
        }

    @Test
    fun messages_surviveSignOutAndRestart() =
        runTest(UnconfinedTestDispatcher()) {
            val repository = repository()
            gateway.messages.emit(MqttMessage("senai/a", "oi"))

            sessionState.value = SessionState.Disconnected(null)
            assertEquals(listOf("oi"), repository.messages.first().map { it.payload })

            // "Reiniciar o app": novo repositório sobre o mesmo banco.
            val restarted = repository()
            assertEquals(listOf("oi"), restarted.messages.first().map { it.payload })
        }

    @Test
    fun message_whenDiskFails_stillNotifiesAndKeepsRunning() =
        runTest(UnconfinedTestDispatcher()) {
            val repository = repository()
            val received = mutableListOf<ReceivedMessage>()
            backgroundScope.launch { repository.incoming.collect { received += it } }
            messageDao.failing = true

            gateway.messages.emit(MqttMessage("senai/a", "oi"))
            messageDao.failing = false
            gateway.messages.emit(MqttMessage("senai/a", "de novo"))

            assertEquals(listOf("oi", "de novo"), received.map { it.payload })
            assertEquals(listOf("de novo"), repository.messages.first().map { it.payload })
        }

    @Test
    fun lastMessageAt_setByMessagesButNotByConfig() =
        runTest(UnconfinedTestDispatcher()) {
            val repository = repository()
            assertEquals(null, repository.lastMessageAt.value)

            gateway.messages.emit(MqttMessage("config/modo", "teste"))
            assertEquals(null, repository.lastMessageAt.value)

            gateway.messages.emit(MqttMessage("senai/a", "oi"))
            assertTrue(repository.lastMessageAt.value != null)
        }

    @Test
    fun online_followsGatewayConnection() =
        runTest(UnconfinedTestDispatcher()) {
            val repository = repository()
            assertTrue(repository.online.value)

            gateway.connected.value = false
            assertFalse(repository.online.value)
        }
}
