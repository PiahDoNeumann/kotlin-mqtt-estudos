package br.senai.mqtt.ui.main

import br.senai.mqtt.data.channel.ReceivedMessage

/** Resumo de um sensor: último valor e histórico recente (do mais antigo ao mais novo) para o gráfico. */
data class SensorSummary(
    val sensor: String,
    val last: Double,
    val ts: Long?,
    val history: List<Double>,
) {
    val min: Double get() = history.min()
    val max: Double get() = history.max()
}

private const val HISTORY_POINTS = 100

/** [messages] vem da mais nova para a mais antiga; mensagens sem leitura reconhecida são ignoradas. */
fun sensorSummaries(messages: List<ReceivedMessage>): List<SensorSummary> =
    messages
        .mapNotNull { it.leitura }
        .groupBy { it.sensor }
        .map { (sensor, readings) ->
            SensorSummary(
                sensor = sensor,
                last = readings.first().valor,
                ts = readings.first().ts,
                history = readings.take(HISTORY_POINTS).map { it.valor }.reversed(),
            )
        }.sortedBy { it.sensor }
