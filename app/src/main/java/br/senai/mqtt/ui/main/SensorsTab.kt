package br.senai.mqtt.ui.main

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import br.senai.mqtt.R
import br.senai.mqtt.data.alert.AlertRule
import br.senai.mqtt.data.alert.forSensor
import java.time.DateTimeException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val TIME_FORMAT = DateTimeFormatter.ofPattern("dd/MM HH:mm:ss").withZone(ZoneId.systemDefault())

/**
 * ts do payload é epoch em segundos; valores gigantes são tratados como milissegundos.
 * O ts vem do broker (não confiável): fora do alcance de [Instant] mostra o número cru, sem derrubar a tela.
 */
internal fun formatTs(ts: Long): String =
    try {
        val instant = if (ts > MILLIS_THRESHOLD) Instant.ofEpochMilli(ts) else Instant.ofEpochSecond(ts)
        TIME_FORMAT.format(instant)
    } catch (e: DateTimeException) {
        ts.toString()
    }

private const val MILLIS_THRESHOLD = 100_000_000_000L

@Composable
fun SensorsTab(
    sensors: List<SensorSummary>,
    rules: List<AlertRule>,
    onSetRule: (AlertRule) -> Unit,
    onRemoveRule: (String) -> Unit,
) {
    var editing by remember { mutableStateOf<String?>(null) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (sensors.isEmpty()) item { Text(stringResource(R.string.sensors_empty)) }
        items(sensors, key = { it.sensor }) { sensor ->
            SensorCard(sensor, rules.forSensor(sensor.sensor), onEditAlert = { editing = sensor.sensor })
        }
    }
    editing?.let { sensor ->
        val current = rules.forSensor(sensor)
        AlertRuleDialog(
            sensor = sensor,
            current = current,
            onSave = {
                onSetRule(it)
                editing = null
            },
            onRemove = {
                onRemoveRule(sensor)
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

@Composable
private fun SensorCard(
    sensor: SensorSummary,
    rule: AlertRule?,
    onEditAlert: () -> Unit,
) {
    val triggered = rule?.triggeredBy(sensor.last) == true
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                Column(Modifier.weight(1f)) {
                    Text(sensor.sensor, style = MaterialTheme.typography.titleMedium)
                    sensor.ts?.let { Text(formatTs(it), style = MaterialTheme.typography.bodySmall) }
                }
                Text(
                    sensor.last.toString(),
                    style = MaterialTheme.typography.headlineMedium,
                    color = if (triggered) MaterialTheme.colorScheme.error else Color.Unspecified,
                )
            }
            LineChart(sensor.history, Modifier.fillMaxWidth().height(80.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.sensor_range, sensor.min, sensor.max, sensor.history.size),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onEditAlert) {
                    Text(
                        when {
                            rule == null -> stringResource(R.string.alert_set)
                            rule.above -> stringResource(R.string.alert_summary_above, rule.limit)
                            else -> stringResource(R.string.alert_summary_below, rule.limit)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AlertRuleDialog(
    sensor: String,
    current: AlertRule?,
    onSave: (AlertRule) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var above by remember { mutableStateOf(current?.above ?: true) }
    var limit by remember { mutableStateOf(current?.limit?.toString().orEmpty()) }
    // NaN e infinito passam em toDoubleOrNull, mas não servem de limite.
    val parsed = limit.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.alert_title, sensor)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = above,
                        onClick = { above = true },
                        label = { Text(stringResource(R.string.alert_above)) },
                    )
                    FilterChip(
                        selected = !above,
                        onClick = { above = false },
                        label = { Text(stringResource(R.string.alert_below)) },
                    )
                }
                OutlinedTextField(
                    value = limit,
                    onValueChange = { limit = it },
                    label = { Text(stringResource(R.string.alert_limit)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = parsed != null, onClick = { parsed?.let { onSave(AlertRule(sensor, above, it)) } }) {
                Text(stringResource(R.string.save))
            }
        },
        dismissButton = {
            Row {
                if (current != null) TextButton(onClick = onRemove) { Text(stringResource(R.string.remove)) }
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
            }
        },
    )
}

/** Linha simples; com um ponto só desenha uma linha reta no meio. */
@Composable
private fun LineChart(
    values: List<Double>,
    modifier: Modifier,
) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        if (values.isEmpty()) return@Canvas
        val min = values.min()
        val range = (values.max() - min).takeIf { it > 0 } ?: 1.0

        fun point(index: Int): Offset {
            val x = if (values.size == 1) 0f else size.width * index / (values.size - 1)
            val y =
                if (values.max() ==
                    min
                ) {
                    size.height / 2
                } else {
                    size.height * (1 - ((values[index] - min) / range).toFloat())
                }
            return Offset(x, y)
        }
        val path = Path()
        values.indices.forEach { i ->
            point(i).let {
                if (i ==
                    0
                ) {
                    path.moveTo(it.x, it.y)
                } else {
                    path.lineTo(it.x, it.y)
                }
            }
        }
        if (values.size == 1) path.lineTo(size.width, point(0).y)
        drawPath(path, color, style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
    }
}
