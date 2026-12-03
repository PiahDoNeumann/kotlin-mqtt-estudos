package br.senai.mqtt.data.mqtt

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LeituraTest {
    @Test
    fun parse_fullPayloadWithExtraField_ignoresExtra() {
        val leitura = parseLeitura("""{"sensor":"temp1","valor":23.5,"ts":1733100000,"extra":"x"}""")
        assertEquals(Leitura("temp1", 23.5, 1733100000), leitura)
    }

    @Test
    fun parse_withoutTs_isNullTs() {
        assertEquals(Leitura("temp1", 1.0, null), parseLeitura("""{"sensor":"temp1","valor":1}"""))
    }

    @Test
    fun parse_missingRequiredField_returnsNull() {
        assertNull(parseLeitura("""{"sensor":"temp1"}"""))
    }

    @Test
    fun parse_plainText_returnsNull() {
        assertNull(parseLeitura("texto-solto"))
    }
}
