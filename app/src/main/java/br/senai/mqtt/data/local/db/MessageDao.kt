package br.senai.mqtt.data.local.db

import androidx.room3.Dao
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import kotlinx.coroutines.flow.Flow

/** Uma mensagem recebida. O id cresce na ordem de chegada, então serve de ordem. */
@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val topic: String,
    val payload: String,
)

@Dao
interface MessageDao {
    /** Mais recente primeiro. */
    @Query("SELECT * FROM messages ORDER BY id DESC LIMIT :limit")
    fun observeLatest(limit: Int): Flow<List<MessageEntity>>

    @Insert
    suspend fun insert(message: MessageEntity)

    /** Apaga tudo, menos as [keep] mais recentes. */
    @Query("DELETE FROM messages WHERE id NOT IN (SELECT id FROM messages ORDER BY id DESC LIMIT :keep)")
    suspend fun trimTo(keep: Int)
}
