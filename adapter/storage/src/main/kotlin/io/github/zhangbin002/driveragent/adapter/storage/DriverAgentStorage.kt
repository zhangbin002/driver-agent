package io.github.zhangbin002.driveragent.adapter.storage

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import io.github.zhangbin002.driveragent.ports.storage.ChatStore
import io.github.zhangbin002.driveragent.ports.storage.CommandJournal
import io.github.zhangbin002.driveragent.ports.storage.ModelSettingsStore
import io.github.zhangbin002.driveragent.ports.workflow.WorkflowStore
import java.io.Closeable

class DriverAgentStorage private constructor(private val database: DriverAgentDatabase) : Closeable {
    val commandJournal: CommandJournal = RoomCommandJournal(database.commands())
    val chatStore: ChatStore = RoomChatStore(database.chat())
    val modelSettingsStore: ModelSettingsStore = RoomModelSettingsStore(database.modelSettings())
    val workflowStore: WorkflowStore = RoomWorkflowStore(database)

    override fun close() = database.close()

    companion object {
        fun open(context: Context): DriverAgentStorage {
            val database = Room.databaseBuilder(
                context.applicationContext,
                DriverAgentDatabase::class.java,
                "driver-agent.db",
            ).build()
            return DriverAgentStorage(database)
        }
    }
}

@Database(
    entities = [
        CommandRow::class,
        ChatTurnRow::class,
        ChatMessageRow::class,
        ChatSummaryRow::class,
        ModelSettingsRow::class,
        WorkflowRow::class,
        WorkflowRunRow::class,
    ],
    version = 1,
    exportSchema = true,
)
internal abstract class DriverAgentDatabase : RoomDatabase() {
    abstract fun commands(): CommandDao
    abstract fun chat(): ChatDao
    abstract fun modelSettings(): ModelSettingsDao
    abstract fun workflows(): WorkflowDao
}
