package br.senai.mqtt.data.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.HttpURLConnection
import java.net.URL
import javax.inject.Inject
import javax.inject.Singleton

/** [url] é a página da Release no GitHub, onde o usuário baixa o APK. */
data class UpdateInfo(
    val version: String,
    val url: String,
)

@Serializable
private data class ReleaseDto(
    val tag_name: String,
    val html_url: String,
)

/** Só aceita X.Y.Z numéricos; "0.1.0-debug" é comparado como 0.1.0. */
internal fun parseVersion(text: String): List<Int>? =
    text
        .removePrefix("v")
        .substringBefore('-')
        .split('.')
        .map { it.toIntOrNull() ?: return null }
        .takeIf { it.isNotEmpty() }

internal fun isNewer(
    latest: String,
    current: String,
): Boolean {
    val a = parseVersion(latest) ?: return false
    val b = parseVersion(current) ?: return false
    for (i in 0 until maxOf(a.size, b.size)) {
        val x = a.getOrElse(i) { 0 }
        val y = b.getOrElse(i) { 0 }
        if (x != y) return x > y
    }
    return false
}

internal fun parseRelease(json: String): UpdateInfo? =
    try {
        val dto = JSON.decodeFromString<ReleaseDto>(json)
        UpdateInfo(dto.tag_name.removePrefix("v"), dto.html_url)
    } catch (e: IllegalArgumentException) {
        null
    }

private val JSON = Json { ignoreUnknownKeys = true }

/** Consulta a última Release pública do GitHub. Qualquer falha de rede vira "sem atualização". */
@Singleton
class UpdateChecker
    @Inject
    constructor() {
        suspend fun newerThan(currentVersion: String): UpdateInfo? =
            withContext(Dispatchers.IO) {
                try {
                    val connection = URL(LATEST_URL).openConnection() as HttpURLConnection
                    connection.connectTimeout = TIMEOUT_MS
                    connection.readTimeout = TIMEOUT_MS
                    connection.setRequestProperty("Accept", "application/vnd.github+json")
                    try {
                        if (connection.responseCode != HttpURLConnection.HTTP_OK) return@withContext null
                        parseRelease(connection.inputStream.bufferedReader().use { it.readText() })
                            ?.takeIf { isNewer(it.version, currentVersion) }
                    } finally {
                        connection.disconnect()
                    }
                } catch (e: java.io.IOException) {
                    null
                }
            }

        private companion object {
            const val LATEST_URL = "https://api.github.com/repos/PiahDoNeumann/kotlin-mqtt-estudos/releases/latest"
            const val TIMEOUT_MS = 10_000
        }
    }
