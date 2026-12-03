package br.senai.mqtt.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.senai.mqtt.data.session.SessionRepository
import br.senai.mqtt.data.session.SessionState
import br.senai.mqtt.service.MqttService
import br.senai.mqtt.ui.connect.ConnectScreen
import br.senai.mqtt.ui.main.MainScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class AppViewModel
    @Inject
    constructor(
        repository: SessionRepository,
    ) : ViewModel() {
        val session = repository.state
    }

/** Raiz: o estado da sessão decide a tela. Conectar ou sair troca a tela sozinho. */
@Composable
fun AppRoot(viewModel: AppViewModel = hiltViewModel()) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    BackgroundService(connected = session == SessionState.Connected)
    when (session) {
        SessionState.Loading -> Unit
        is SessionState.Disconnected -> ConnectScreen()
        SessionState.Connected -> MainScreen()
    }
}

/**
 * Mantém a conexão viva com o app em segundo plano: serviço em primeiro plano enquanto
 * conectado. No Android 13+ pede a permissão de notificação (sem ela o serviço roda, mas não avisa).
 */
@Composable
private fun BackgroundService(connected: Boolean) {
    val context = LocalContext.current
    val requestPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(connected) {
        val intent = Intent(context, MqttService::class.java)
        if (connected) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                requestPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            ContextCompat.startForegroundService(context, intent)
        } else {
            context.stopService(intent)
        }
    }
}
