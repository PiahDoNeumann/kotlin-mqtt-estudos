package br.senai.mqtt.ui.main

import br.senai.mqtt.data.channel.ReceivedMessage
import br.senai.mqtt.data.mqtt.Leitura
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SensorSummaryTest {
    private fun msg(
        sensor: String,
        valor: Double,
        ts: Long? = null,
    ) = ReceivedMessage("t", "p", Leitura(sensor, valor, ts))

    @Test
    fun groupsBySensor_lastIsNewest_historyIsOldestFirst() {
        // Lista vem da mais nova para a mais antiga.
        val summaries = sensorSummaries(listOf(msg("b", 3.0, 30), msg("a", 2.0), msg("b", 1.0, 10)))

        assertEquals(listOf("a", "b"), summaries.map { it.sensor })
        val b = summaries[1]
        assertEquals(3.0, b.last, 0.0)
        assertEquals(30L, b.ts)
        assertEquals(listOf(1.0, 3.0), b.history)
        assertEquals(1.0, b.min, 0.0)
        assertEquals(3.0, b.max, 0.0)
    }

    @Test
    fun ignoresUnrecognizedMessages() {
        val summaries = sensorSummaries(listOf(ReceivedMessage("t", "texto", null), msg("a", 1.0)))
        assertEquals(listOf("a"), summaries.map { it.sensor })
    }

    @Test
    fun history_isCappedAtNewest100() {
        val messages = (1000 downTo 1).map { msg("a", it.toDouble()) }
        val history = sensorSummaries(messages).single().history
        assertEquals(100, history.size)
        assertEquals(901.0, history.first(), 0.0)
        assertEquals(1000.0, history.last(), 0.0)
    }

    @Test
    fun noMessages_noSensors() {
        assertTrue(sensorSummaries(emptyList()).isEmpty())
    }
}
