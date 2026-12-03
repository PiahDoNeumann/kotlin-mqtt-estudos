package br.senai.mqtt.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {
    @Test
    fun isNewer_comparesNumerically() {
        assertTrue(isNewer("0.2.0", "0.1.0"))
        assertTrue(isNewer("0.10.0", "0.9.0"))
        assertTrue(isNewer("1.0", "0.9.9"))
        assertFalse(isNewer("0.1.0", "0.1.0"))
        assertFalse(isNewer("0.1.0", "0.2.0"))
    }

    @Test
    fun isNewer_ignoresDebugSuffixAndVPrefix() {
        assertFalse(isNewer("v0.1.0", "0.1.0-debug"))
        assertTrue(isNewer("v0.2.0", "0.1.0-debug"))
    }

    @Test
    fun isNewer_isFalseForGarbage() {
        assertFalse(isNewer("beta", "0.1.0"))
        assertFalse(isNewer("0.2.0", ""))
    }

    @Test
    fun parseRelease_readsTagAndUrl() {
        val json = """{"tag_name":"v0.2.0","html_url":"https://github.com/x/y/releases/tag/v0.2.0","draft":false}"""
        assertEquals(UpdateInfo("0.2.0", "https://github.com/x/y/releases/tag/v0.2.0"), parseRelease(json))
    }

    @Test
    fun parseRelease_returnsNullForUnexpectedBody() {
        assertNull(parseRelease("""{"message":"Not Found"}"""))
        assertNull(parseRelease("not json"))
    }
}
