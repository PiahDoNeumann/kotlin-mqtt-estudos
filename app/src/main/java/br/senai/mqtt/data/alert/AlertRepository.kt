package br.senai.mqtt.data.alert

import br.senai.mqtt.data.local.AlertStore
import br.senai.mqtt.di.ApplicationScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AlertRepository
    @Inject
    constructor(
        private val store: AlertStore,
        @ApplicationScope scope: CoroutineScope,
    ) {
        private val _rules = MutableStateFlow<List<AlertRule>>(emptyList())
        val rules: StateFlow<List<AlertRule>> = _rules.asStateFlow()

        init {
            scope.launch { _rules.value = store.load() }
        }

        /** Troca a regra do sensor, se já existir. */
        suspend fun set(rule: AlertRule) = update { it.filter { old -> old.sensor != rule.sensor } + rule }

        suspend fun remove(sensor: String) = update { it.filter { old -> old.sensor != sensor } }

        private suspend fun update(change: (List<AlertRule>) -> List<AlertRule>) {
            _rules.value = change(_rules.value)
            store.save(_rules.value)
        }
    }
