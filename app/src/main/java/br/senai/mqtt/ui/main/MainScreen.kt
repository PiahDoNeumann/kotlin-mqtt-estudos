package br.senai.mqtt.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import br.senai.mqtt.R
import br.senai.mqtt.data.alert.AlertRule
import br.senai.mqtt.data.channel.ReceivedMessage
import br.senai.mqtt.ui.VersionFooter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun MainScreen(viewModel: MainViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    MainContent(
        state = state,
        onAddChannel = viewModel::addChannel,
        onRemoveChannel = viewModel::removeChannel,
        onSetConfig = viewModel::setConfig,
        onClearConfig = viewModel::clearConfig,
        onSetAlert = viewModel::setAlert,
        onRemoveAlert = viewModel::removeAlert,
        onDisconnect = viewModel::disconnect,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainContent(
    state: MainUiState,
    onAddChannel: (String) -> Unit,
    onRemoveChannel: (String) -> Unit,
    onSetConfig: (String, String) -> Unit,
    onClearConfig: (String) -> Unit,
    onSetAlert: (AlertRule) -> Unit,
    onRemoveAlert: (String) -> Unit,
    onDisconnect: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf(R.string.tab_channels, R.string.tab_sensors, R.string.tab_messages, R.string.tab_config)

    Scaffold(
        bottomBar = { VersionFooter() },
        topBar = {
            TopAppBar(
                title = { TitleWithStatus(state.online, state.lastMessageAt) },
                actions = { TextButton(onClick = onDisconnect) { Text(stringResource(R.string.disconnect)) } },
            )
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            PrimaryScrollableTabRow(selectedTabIndex = tab, edgePadding = 0.dp) {
                tabs.forEachIndexed { index, title ->
                    Tab(selected = tab == index, onClick = { tab = index }, text = { Text(stringResource(title)) })
                }
            }
            if (state.failed) {
                Text(
                    stringResource(R.string.action_failed),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(16.dp),
                )
            }
            when (tab) {
                0 -> ChannelsTab(state.channels, onAddChannel, onRemoveChannel)
                1 ->
                    SensorsTab(
                        sensors = remember(state.messages) { sensorSummaries(state.messages) },
                        rules = state.alerts,
                        onSetRule = onSetAlert,
                        onRemoveRule = onRemoveAlert,
                    )
                2 -> MessagesTab(state.messages)
                else -> ConfigTab(state.config, onSetConfig, onClearConfig)
            }
        }
    }
}

private val CLOCK_FORMAT = DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault())

/** Nome do app com uma linha de estado: ponto verde conectado, âmbar reconectando, e a hora da última mensagem. */
@Composable
private fun TitleWithStatus(
    online: Boolean,
    lastMessageAt: Long?,
) {
    Column {
        Text(stringResource(R.string.app_name))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier
                    .size(8.dp)
                    .background(if (online) Color(ONLINE_COLOR) else Color(OFFLINE_COLOR), CircleShape),
            )
            val status = stringResource(if (online) R.string.status_online else R.string.status_offline)
            val last =
                lastMessageAt
                    ?.let {
                        " · " +
                            stringResource(R.string.status_last_message, CLOCK_FORMAT.format(Instant.ofEpochMilli(it)))
                    }.orEmpty()
            Text(status + last, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private const val ONLINE_COLOR = 0xFF2E7D32
private const val OFFLINE_COLOR = 0xFFF9A825

@Composable
private fun ChannelsTab(
    channels: List<String>,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf("") }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            AddRow(filter, { filter = it }, stringResource(R.string.channel_hint), stringResource(R.string.subscribe)) {
                onAdd(filter)
                filter = ""
            }
        }
        if (channels.isEmpty()) item { Text(stringResource(R.string.channels_empty)) }
        items(channels, key = { it }) { channel ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(channel, Modifier.weight(1f))
                TextButton(onClick = { onRemove(channel) }) { Text(stringResource(R.string.remove)) }
            }
        }
    }
}

@Composable
private fun MessagesTab(messages: List<ReceivedMessage>) {
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (messages.isEmpty()) item { Text(stringResource(R.string.messages_empty)) }
        items(messages) { message ->
            Column {
                Text(message.topic, style = MaterialTheme.typography.labelLarge)
                val leitura = message.leitura
                Text(
                    if (leitura != null) {
                        stringResource(R.string.leitura_format, leitura.sensor, leitura.valor)
                    } else {
                        stringResource(R.string.payload_unrecognized, message.payload)
                    },
                )
            }
        }
    }
}

@Composable
private fun ConfigTab(
    config: Map<String, String>,
    onSet: (String, String) -> Unit,
    onClear: (String) -> Unit,
) {
    var key by rememberSaveable { mutableStateOf("") }
    var value by rememberSaveable { mutableStateOf("") }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    key,
                    { key = it },
                    Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.config_key)) },
                    singleLine = true,
                )
                AddRow(value, { value = it }, stringResource(R.string.config_value), stringResource(R.string.save)) {
                    onSet(key, value)
                    key = ""
                    value = ""
                }
            }
        }
        if (config.isEmpty()) item { Text(stringResource(R.string.config_empty)) }
        items(config.entries.sortedBy { it.key }, key = { it.key }) { entry ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${entry.key} = ${entry.value}", Modifier.weight(1f))
                TextButton(onClick = { onClear(entry.key) }) { Text(stringResource(R.string.remove)) }
            }
        }
    }
}

@Composable
private fun AddRow(
    text: String,
    onTextChange: (String) -> Unit,
    label: String,
    buttonLabel: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(text, onTextChange, Modifier.weight(1f), label = { Text(label) }, singleLine = true)
        Button(onClick = onClick, enabled = text.isNotBlank()) { Text(buttonLabel) }
    }
}
