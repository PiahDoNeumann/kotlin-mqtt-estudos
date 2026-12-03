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
import br.senai.mqtt.data.alert.AlertRepository
import br.senai.mqtt.data.alert.forSensor
import br.senai.mqtt.data.alert.shouldNotify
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

    @Inject
    lateinit var alerts: AlertRepository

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
            statusNotification(channels.online.value),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
        )
        // A notificação fixa acompanha a conexão: sem rede ela não pode continuar dizendo "Conectado".
        scope.launch { channels.online.collect(::updateStatus) }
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

    @SuppressLint("MissingPermission") // areNotificationsEnabled() cobre a permissão do Android 13+.
    private fun updateStatus(online: Boolean) {
        val manager = NotificationManagerCompat.from(this)
        if (manager.areNotificationsEnabled()) manager.notify(STATUS_ID, statusNotification(online))
    }

    private fun statusNotification(online: Boolean) =
        notification(
            STATUS_CHANNEL,
            getString(R.string.app_name),
            getString(if (online) R.string.status_connected else R.string.status_offline),
        ).setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()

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
        val leitura = message.leitura
        val rules = alerts.rules.value
        if (!shouldNotify(leitura, rules)) return
        val manager = NotificationManagerCompat.from(this)
        if (!manager.areNotificationsEnabled()) return
        val rule = leitura?.let { rules.forSensor(it.sensor) }
        val text =
            when {
                leitura != null && rule != null ->
                    getString(
                        if (rule.above) R.string.alert_notification_above else R.string.alert_notification_below,
                        leitura.sensor,
                        leitura.valor,
                        rule.limit,
                    )
                leitura != null -> getString(R.string.leitura_format, leitura.sensor, leitura.valor)
                else -> message.payload
            }
        // Um id por tópico (e por sensor, se for leitura): a mensagem nova substitui a anterior do mesmo item.
        val id = if (leitura != null) "${message.topic}/${leitura.sensor}".hashCode() else message.topic.hashCode()
        manager.notify(id, notification(MESSAGES_CHANNEL, message.topic, text).build())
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
