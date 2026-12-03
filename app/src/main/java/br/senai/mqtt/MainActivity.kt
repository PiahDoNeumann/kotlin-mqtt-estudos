package br.senai.mqtt

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import br.senai.mqtt.ui.AppRoot
import br.senai.mqtt.ui.theme.MqttTheme
import dagger.hilt.android.AndroidEntryPoint

/** Única Activity do app. @AndroidEntryPoint permite injetar via hiltViewModel(). */
@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MqttTheme {
                AppRoot()
            }
        }
    }
}
