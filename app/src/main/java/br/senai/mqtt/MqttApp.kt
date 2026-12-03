package br.senai.mqtt

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/** Ponto de entrada do processo. @HiltAndroidApp gera o container de DI. */
@HiltAndroidApp
class MqttApp : Application()
