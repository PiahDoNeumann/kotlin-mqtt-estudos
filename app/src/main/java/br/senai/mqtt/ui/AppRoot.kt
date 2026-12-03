package br.senai.mqtt.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import br.senai.mqtt.BuildConfig
import br.senai.mqtt.R
import br.senai.mqtt.data.session.SessionRepository
import br.senai.mqtt.data.session.SessionState
import br.senai.mqtt.data.update.UpdateChecker
import br.senai.mqtt.data.update.UpdateInfo
import br.senai.mqtt.service.MqttService
import br.senai.mqtt.ui.connect.ConnectScreen
import br.senai.mqtt.ui.main.MainScreen
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class AppViewModel
    @Inject
    constructor(
        repository: SessionRepository,
        checker: UpdateChecker,
    ) : ViewModel() {
        val session = repository.state

        private val _update = MutableStateFlow<UpdateInfo?>(null)
        val update: StateFlow<UpdateInfo?> = _update.asStateFlow()

        init {
            viewModelScope.launch { _update.value = checker.newerThan(BuildConfig.VERSION_NAME) }
        }

        fun dismissUpdate() {
            _update.value = null
        }
    }

/** Raiz: o estado da sessão decide a tela. Conectar ou sair troca a tela sozinho. */
@Composable
fun AppRoot(viewModel: AppViewModel = hiltViewModel()) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    val update by viewModel.update.collectAsStateWithLifecycle()
    BackgroundService(connected = session == SessionState.Connected)
    update?.let { UpdateDialog(it, onDismiss = viewModel::dismissUpdate) }
    when (session) {
        SessionState.Loading ->
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
        is SessionState.Disconnected -> ConnectScreen()
        SessionState.Connected -> MainScreen()
    }
}

/** Avisa de uma Release nova; "Baixar" abre a página dela no navegador. */
@Composable
private fun UpdateDialog(
    update: UpdateInfo,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.update_title)) },
        text = { Text(stringResource(R.string.update_message, update.version)) },
        confirmButton = {
            TextButton(onClick = {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(update.url)))
                onDismiss()
            }) { Text(stringResource(R.string.update_download)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.update_later)) } },
    )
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
