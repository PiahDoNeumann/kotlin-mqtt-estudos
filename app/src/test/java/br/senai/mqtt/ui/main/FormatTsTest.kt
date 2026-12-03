package br.senai.mqtt.ui.main

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class FormatTsTest {
    @Test
    fun secondsAndMillis_formatTheSameInstant() {
        assertEquals(formatTs(1_733_100_000L), formatTs(1_733_100_000_000L))
    }

    @Test
    fun outOfRangeTs_fallsBackToRawNumber() {
        assertEquals(Long.MIN_VALUE.toString(), formatTs(Long.MIN_VALUE))
        formatTs(Long.MAX_VALUE) // não lança
    }

    @Test
    fun normalTs_isFormatted() {
        assertNotEquals("1733100000", formatTs(1_733_100_000L))
    }
}
