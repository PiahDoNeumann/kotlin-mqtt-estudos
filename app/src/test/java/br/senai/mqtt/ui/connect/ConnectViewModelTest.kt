package br.senai.mqtt.ui.connect

import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import app.cash.turbine.test
import br.senai.mqtt.MainDispatcherRule
import br.senai.mqtt.data.local.StoredConnection
import br.senai.mqtt.data.mqtt.ConnectError
import br.senai.mqtt.data.mqtt.ConnectionParams
import br.senai.mqtt.data.session.SessionRepository
import br.senai.mqtt.data.session.SessionState
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ConnectViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository =
        mockk<SessionRepository> {
            every { state } returns
                MutableStateFlow(SessionState.Disconnected(StoredConnection("h.example", "vh", "alice", "pw")))
        }

    @Test
    fun init_prefillsFromLastConnection() {
        val viewModel = ConnectViewModel(repository)
        assertEquals(ConnectUiState("h.example", "vh", "alice"), viewModel.state.value)
        assertEquals("pw", viewModel.password.text.toString())
    }

    @Test
    fun onConnect_sendsTypedValues() =
        runTest {
            coEvery { repository.connect(any()) } returns null
            val viewModel = ConnectViewModel(repository)
            viewModel.password.setTextAndPlaceCursorAtEnd("secret")

            viewModel.state.test {
                skipItems(1)
                viewModel.onConnect()
                assertTrue(awaitItem().isLoading)
                assertEquals(ConnectUiState("h.example", "vh", "alice"), awaitItem())
            }
            coVerify { repository.connect(ConnectionParams("h.example", "vh", "alice", "secret")) }
        }

    @Test
    fun onConnect_wrongPassword_showsError() =
        runTest {
            coEvery { repository.connect(any()) } returns ConnectError.InvalidCredentials
            val viewModel = ConnectViewModel(repository)

            viewModel.state.test {
                skipItems(1)
                viewModel.onConnect()
                skipItems(1)
                assertEquals(ConnectError.InvalidCredentials, awaitItem().error)
            }
        }
}
