package br.senai.mqtt.data.mqtt

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Payload enviado pelo Node-RED: {"sensor":"temp1","valor":23.5,"ts":1733100000}. */
@Serializable
data class Leitura(
    val sensor: String,
    val valor: Double,
    val ts: Long? = null,
)

private val json = Json { ignoreUnknownKeys = true }

/** null se o texto não for um JSON de leitura válido. */
fun parseLeitura(payload: String): Leitura? = runCatching { json.decodeFromString<Leitura>(payload) }.getOrNull()
