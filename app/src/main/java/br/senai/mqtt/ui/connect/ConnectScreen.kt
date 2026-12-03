package br.senai.mqtt.ui.connect

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.senai.mqtt.R
import br.senai.mqtt.data.mqtt.ConnectError
import br.senai.mqtt.ui.VersionFooter
import br.senai.mqtt.ui.theme.MqttTheme

@Composable
fun ConnectScreen(viewModel: ConnectViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    ConnectContent(
        state = state,
        password = viewModel.password,
        onHostChange = viewModel::onHostChange,
        onVhostChange = viewModel::onVhostChange,
        onUserChange = viewModel::onUserChange,
        onConnect = viewModel::onConnect,
    )
}

@Composable
fun ConnectContent(
    state: ConnectUiState,
    password: TextFieldState,
    onHostChange: (String) -> Unit,
    onVhostChange: (String) -> Unit,
    onUserChange: (String) -> Unit,
    onConnect: () -> Unit,
) {
    Scaffold(bottomBar = { VersionFooter() }) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .imePadding()
                    .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.connect_title), style = MaterialTheme.typography.headlineMedium)

            OutlinedTextField(
                value = state.host,
                onValueChange = onHostChange,
                label = { Text(stringResource(R.string.connect_host)) },
                singleLine = true,
                enabled = !state.isLoading,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.vhost,
                onValueChange = onVhostChange,
                label = { Text(stringResource(R.string.connect_vhost)) },
                singleLine = true,
                enabled = !state.isLoading,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.user,
                onValueChange = onUserChange,
                label = { Text(stringResource(R.string.connect_user)) },
                singleLine = true,
                enabled = !state.isLoading,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                modifier = Modifier.fillMaxWidth(),
            )
            var showPassword by remember { mutableStateOf(false) }
            OutlinedSecureTextField(
                state = password,
                textObfuscationMode =
                    if (showPassword) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            painter =
                                painterResource(
                                    if (showPassword) R.drawable.ic_visibility_off else R.drawable.ic_visibility,
                                ),
                            contentDescription =
                                stringResource(if (showPassword) R.string.password_hide else R.string.password_show),
                        )
                    }
                },
                label = { Text(stringResource(R.string.connect_password)) },
                enabled = !state.isLoading,
                isError = state.error != null,
                supportingText = state.error?.let { { Text(connectErrorMessage(it)) } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                onKeyboardAction = { onConnect() },
                modifier = Modifier.fillMaxWidth(),
            )

            if (state.retrying) {
                Text(stringResource(R.string.connect_retrying), style = MaterialTheme.typography.bodyMedium)
            }

            Button(
                onClick = onConnect,
                enabled = !state.isLoading,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.isLoading) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.connect_submit))
                }
            }
        }
    }
}

@Composable
private fun connectErrorMessage(error: ConnectError): String =
    stringResource(
        when (error) {
            ConnectError.EmptyFields -> R.string.error_empty_fields
            ConnectError.InvalidCredentials -> R.string.error_invalid_credentials
            ConnectError.Unreachable -> R.string.error_unreachable
        },
    )

@Preview(showBackground = true)
@Composable
private fun ConnectContentPreview() {
    MqttTheme {
        ConnectContent(ConnectUiState("exemplo.lmq.cloudamqp.com", "vhost", "user"), TextFieldState(), {}, {}, {}, {})
    }
}
