package io.github.zhangbin002.driveragent.adapter.storage

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import io.github.zhangbin002.driveragent.domain.chat.ChatMessage
import io.github.zhangbin002.driveragent.domain.chat.ChatRole
import io.github.zhangbin002.driveragent.domain.chat.ToolCall
import io.github.zhangbin002.driveragent.ports.storage.ChatHistory
import io.github.zhangbin002.driveragent.ports.storage.ChatStore
import io.github.zhangbin002.driveragent.ports.storage.ChatSummary
import io.github.zhangbin002.driveragent.ports.storage.StoredChatTurn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

internal class RoomChatStore(private val dao: ChatDao) : ChatStore {
    override suspend fun load(): ChatHistory = withContext(Dispatchers.IO) { dao.load().toHistory() }

    override suspend fun append(turnId: String, messages: List<ChatMessage>) = withContext(Dispatchers.IO) {
        dao.append(turnId, messages.map { it.toRow(turnId) })
    }

    override suspend fun saveSummary(summary: ChatSummary) = withContext(Dispatchers.IO) {
        dao.saveSummary(ChatSummaryRow(throughTurnId = summary.throughTurnId, text = summary.text))
    }
}

@Dao
internal abstract class ChatDao {
    @Transaction
    open fun load() = ChatRows(turns(), messages(), summary())

    @Transaction
    open fun append(turnId: String, messages: List<ChatMessageRow>) {
        insertTurn(ChatTurnRow(turnId = turnId))
        insertMessages(messages)
    }

    @Query("SELECT * FROM chat_turns ORDER BY sequence")
    protected abstract fun turns(): List<ChatTurnRow>

    @Query("SELECT * FROM chat_messages ORDER BY sequence")
    protected abstract fun messages(): List<ChatMessageRow>

    @Query("SELECT * FROM chat_summary WHERE id = 1")
    protected abstract fun summary(): ChatSummaryRow?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    protected abstract fun insertTurn(row: ChatTurnRow)

    @Insert
    protected abstract fun insertMessages(rows: List<ChatMessageRow>)

    @Upsert
    abstract fun saveSummary(row: ChatSummaryRow)
}

@Entity(tableName = "chat_turns", indices = [Index(value = ["turn_id"], unique = true)])
internal data class ChatTurnRow(
    @ColumnInfo(name = "turn_id") val turnId: String,
    @PrimaryKey(autoGenerate = true) val sequence: Long = 0,
)

@Entity(
    tableName = "chat_messages",
    foreignKeys = [ForeignKey(ChatTurnRow::class, ["turn_id"], ["turn_id"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("turn_id")],
)
internal data class ChatMessageRow(
    @ColumnInfo(name = "turn_id") val turnId: String,
    val role: String,
    val content: String,
    @ColumnInfo(name = "tool_calls_json") val toolCallsJson: String,
    @ColumnInfo(name = "tool_call_id") val toolCallId: String?,
    @PrimaryKey(autoGenerate = true) val sequence: Long = 0,
)

@Entity(tableName = "chat_summary")
internal data class ChatSummaryRow(
    @ColumnInfo(name = "through_turn_id") val throughTurnId: String,
    val text: String,
    @PrimaryKey val id: Int = 1,
)

internal class ChatRows(val turns: List<ChatTurnRow>, val messages: List<ChatMessageRow>, val summary: ChatSummaryRow?)

private fun ChatRows.toHistory(): ChatHistory {
    val messagesByTurn = messages.groupBy(ChatMessageRow::turnId)
    val history = turns.map { turn ->
        StoredChatTurn(turn.turnId, messagesByTurn[turn.turnId].orEmpty().map(ChatMessageRow::toMessage))
    }
    return ChatHistory(history, summary?.let { ChatSummary(it.throughTurnId, it.text) })
}

private fun ChatMessage.toRow(turnId: String) = ChatMessageRow(
    turnId,
    role.toStoredValue(),
    content,
    buildJsonArray { toolCalls.forEach { add(it.toJson()) } }.toString(),
    toolCallId,
)

private fun ChatMessageRow.toMessage() = ChatMessage(
    roleFromStorage(role),
    content,
    Json.parseToJsonElement(toolCallsJson).jsonArray.map { it.jsonObject.toToolCall() },
    toolCallId,
)

private fun ToolCall.toJson() = buildJsonObject {
    put("id", id)
    put("name", name)
    put("argumentsJson", argumentsJson)
}

private fun JsonObject.toToolCall() = ToolCall(
    getValue("id").jsonPrimitive.content,
    getValue("name").jsonPrimitive.content,
    getValue("argumentsJson").jsonPrimitive.content,
)

private fun ChatRole.toStoredValue() = when (this) {
    ChatRole.SYSTEM -> "system"
    ChatRole.USER -> "user"
    ChatRole.ASSISTANT -> "assistant"
    ChatRole.TOOL -> "tool"
}

private fun roleFromStorage(value: String) = when (value) {
    "system" -> ChatRole.SYSTEM
    "user" -> ChatRole.USER
    "assistant" -> ChatRole.ASSISTANT
    "tool" -> ChatRole.TOOL
    else -> error("Unsupported persisted chat role")
}
