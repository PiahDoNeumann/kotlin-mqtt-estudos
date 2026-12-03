package br.senai.mqtt.data.local.db

import androidx.room3.Database
import androidx.room3.RoomDatabase

/** Histórico local das mensagens recebidas. */
@Database(entities = [MessageEntity::class], version = 1, exportSchema = false)
abstract class MqttDatabase : RoomDatabase() {
    abstract fun messageDao(): MessageDao
}
