package com.driveragent.vehicle.adapter.storage

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.driveragent.vehicle.ports.storage.ChatStore
import com.driveragent.vehicle.ports.storage.CommandJournal
import com.driveragent.vehicle.ports.storage.ModelSettingsStore
import com.driveragent.vehicle.ports.workflow.WorkflowStore
import java.io.Closeable

private val MIGRATION_1_2: Migration = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE command_journal ADD COLUMN command_signal_key TEXT")
        db.execSQL("ALTER TABLE command_journal ADD COLUMN command_signal_kind TEXT")
        db.execSQL("ALTER TABLE command_journal ADD COLUMN command_signal_number REAL")
        db.execSQL("ALTER TABLE command_journal ADD COLUMN command_signal_flag INTEGER")
        db.execSQL("ALTER TABLE command_journal ADD COLUMN audit_riskLevel TEXT")
        db.execSQL("ALTER TABLE command_journal ADD COLUMN audit_rule TEXT")
        db.execSQL("ALTER TABLE command_journal ADD COLUMN audit_reason TEXT")
        db.execSQL("ALTER TABLE command_journal ADD COLUMN audit_denied INTEGER")
        db.execSQL("ALTER TABLE command_journal ADD COLUMN audit_decision_snapshot TEXT")
        db.execSQL("ALTER TABLE command_journal ADD COLUMN audit_at_millis INTEGER")
    }
}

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
            ).addMigrations(MIGRATION_1_2).build()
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
    version = 2,
    exportSchema = true,
)
internal abstract class DriverAgentDatabase : RoomDatabase() {
    abstract fun commands(): CommandDao
    abstract fun chat(): ChatDao
    abstract fun modelSettings(): ModelSettingsDao
    abstract fun workflows(): WorkflowDao
}
