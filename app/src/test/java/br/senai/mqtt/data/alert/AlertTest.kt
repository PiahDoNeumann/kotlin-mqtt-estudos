@file:OptIn(ExperimentalCoroutinesApi::class)

package br.senai.mqtt.data.alert

import br.senai.mqtt.data.local.AlertStore
import br.senai.mqtt.data.mqtt.Leitura
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private class MemoryAlertStore(
    var saved: List<AlertRule> = emptyList(),
) : AlertStore {
    override suspend fun load(): List<AlertRule> = saved

    override suspend fun save(rules: List<AlertRule>) {
        saved = rules
    }
}

class AlertTest {
    private val above30 = AlertRule("temp1", above = true, limit = 30.0)
    private val below50 = AlertRule("umid1", above = false, limit = 50.0)

    @Test
    fun triggeredBy_isStrictAtTheLimit() {
        assertTrue(above30.triggeredBy(30.1))
        assertFalse(above30.triggeredBy(30.0))
        assertTrue(below50.triggeredBy(49.9))
        assertFalse(below50.triggeredBy(50.0))
    }

    @Test
    fun shouldNotify_sensorWithRuleOnlyWhenItTriggers() {
        val rules = listOf(above30)
        assertTrue(shouldNotify(Leitura("temp1", 31.0), rules))
        assertFalse(shouldNotify(Leitura("temp1", 25.0), rules))
    }

    @Test
    fun shouldNotify_withoutRuleOrNotAReading_alwaysNotifies() {
        val rules = listOf(above30)
        assertTrue(shouldNotify(Leitura("umid1", 10.0), rules))
        assertTrue(shouldNotify(null, rules))
    }

    private fun TestScope.repository(store: AlertStore) = AlertRepository(store, backgroundScope)

    @Test
    fun set_replacesRuleOfSameSensorAndPersists() =
        runTest(UnconfinedTestDispatcher()) {
            val store = MemoryAlertStore()
            val repository = repository(store)

            repository.set(above30)
            repository.set(above30.copy(limit = 35.0))
            repository.set(below50)

            assertEquals(listOf(above30.copy(limit = 35.0), below50), repository.rules.value)
            assertEquals(repository.rules.value, store.saved)
        }

    @Test
    fun remove_deletesRule_andRulesSurviveRestart() =
        runTest(UnconfinedTestDispatcher()) {
            val store = MemoryAlertStore(listOf(above30, below50))
            val repository = repository(store)
            assertEquals(listOf(above30, below50), repository.rules.value)

            repository.remove("temp1")

            assertEquals(listOf(below50), repository(store).rules.value)
        }
}
