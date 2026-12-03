package br.senai.mqtt.data.alert

import br.senai.mqtt.data.mqtt.Leitura
import kotlinx.serialization.Serializable

/** Alerta de um sensor: dispara quando o valor passa do [limit] (acima ou abaixo). Uma regra por sensor. */
@Serializable
data class AlertRule(
    val sensor: String,
    val above: Boolean,
    val limit: Double,
) {
    fun triggeredBy(valor: Double): Boolean = if (above) valor > limit else valor < limit
}

fun List<AlertRule>.forSensor(sensor: String): AlertRule? = firstOrNull { it.sensor == sensor }

/**
 * Sensor com regra só notifica quando a regra dispara; sensor sem regra e mensagem que não é
 * leitura notificam sempre (comportamento de antes das regras).
 */
fun shouldNotify(
    leitura: Leitura?,
    rules: List<AlertRule>,
): Boolean {
    val rule = leitura?.let { rules.forSensor(it.sensor) } ?: return true
    return rule.triggeredBy(leitura.valor)
}
