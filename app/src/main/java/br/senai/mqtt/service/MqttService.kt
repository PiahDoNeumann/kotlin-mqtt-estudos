package br.senai.mqtt.service

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import br.senai.mqtt.MainActivity
import br.senai.mqtt.R
import br.senai.mqtt.data.channel.ChannelRepository
import br.senai.mqtt.data.channel.ReceivedMessage
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Serviço em primeiro plano: mantém o processo vivo (e a conexão MQTT aberta) com o app
 * em segundo plano e notifica cada mensagem nova. Iniciado ao conectar, parado ao sair.
 */
@AndroidEntryPoint
class MqttService : Service() {
    @Inject
    lateinit var channels: ChannelRepository

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(STATUS_CHANNEL, getString(R.string.channel_status), NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(
                MESSAGES_CHANNEL,
                getString(R.string.channel_messages),
                NotificationManager.IMPORTANCE_DEFAULT,
            ),
        )
        ServiceCompat.startForeground(
            this,
            STATUS_ID,
            notification(STATUS_CHANNEL, getString(R.string.app_name), getString(R.string.status_connected))
                .setOngoing(true)
                .build(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        scope.launch { channels.incoming.collect(::notify) }
    }

    // Se o sistema matar o serviço, não reinicia: sem sessão conectada ele não tem o que fazer.
    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int = START_NOT_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    // Com o app visível a lista já mostra a mensagem: notificar seria ruído.
    @SuppressLint("MissingPermission") // areNotificationsEnabled() cobre a permissão do Android 13+.
    private fun notify(message: ReceivedMessage) {
        if (ProcessLifecycleOwner
                .get()
                .lifecycle.currentState
                .isAtLeast(Lifecycle.State.STARTED)
        ) {
            return
        }
        val manager = NotificationManagerCompat.from(this)
        if (!manager.areNotificationsEnabled()) return
        val text =
            message.leitura?.let { getString(R.string.leitura_format, it.sensor, it.valor) } ?: message.payload
        // Um id por tópico: a mensagem nova substitui a anterior do mesmo canal.
        manager.notify(message.topic.hashCode(), notification(MESSAGES_CHANNEL, message.topic, text).build())
    }

    private fun notification(
        channel: String,
        title: String,
        text: String,
    ) = NotificationCompat
        .Builder(this, channel)
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(title)
        .setContentText(text)
        .setContentIntent(
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            ),
        ).setAutoCancel(true)

    private companion object {
        const val STATUS_CHANNEL = "mqtt_status"
        const val MESSAGES_CHANNEL = "mqtt_messages"
        const val STATUS_ID = 1
    }
}
