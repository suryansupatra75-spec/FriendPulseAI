package com.friendpulse.ai.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.ConnectedApp
import com.friendpulse.ai.model.ReplyStyle
import com.friendpulse.ai.model.VoiceMacro

/**
 * Local SQLite schema and initial seed data for FriendPulse AI.
 */
class DatabaseHelper(context: Context) : SQLiteOpenHelper(
    context.applicationContext ?: context,
    DATABASE_NAME,
    null,
    DATABASE_VERSION
) {

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        createTables(db)
        createIndexes(db)
        seedBuiltInData(db)
        seedDefaultVoiceMacros(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            addColumnIfMissing(db, TABLE_THREADS, COL_CONTACT_NOTES, "TEXT NOT NULL DEFAULT ''")
            addColumnIfMissing(db, TABLE_THREADS, COL_IS_VIP, "INTEGER NOT NULL DEFAULT 0")
            addColumnIfMissing(db, TABLE_THREADS, COL_IS_BLOCKED, "INTEGER NOT NULL DEFAULT 0")
            createTables(db)
            createIndexes(db)
            seedBuiltInData(db)
            seedDefaultVoiceMacros(db)
        }
        if (oldVersion < 3) {
            addColumnIfMissing(db, TABLE_THREADS, COL_REPLY_MODE, "TEXT NOT NULL DEFAULT 'DEFAULT'")
        }
    }

    /**
     * Ensures built-in agents and default messaging app entries exist without overwriting edits.
     */
    fun ensureSeeded(db: SQLiteDatabase = writableDatabase) {
        db.beginTransaction()
        try {
            seedBuiltInData(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun addColumnIfMissing(
        db: SQLiteDatabase,
        tableName: String,
        columnName: String,
        columnDef: String
    ) {
        val existingColumns = mutableSetOf<String>()
        db.rawQuery("PRAGMA table_info($tableName)", null).use { cursor ->
            val nameIdx = cursor.getColumnIndex("name")
            while (cursor.moveToNext()) {
                if (nameIdx >= 0) {
                    existingColumns.add(cursor.getString(nameIdx).lowercase())
                }
            }
        }
        if (!existingColumns.contains(columnName.lowercase())) {
            db.execSQL("ALTER TABLE $tableName ADD COLUMN $columnName $columnDef")
        }
    }

    private fun createTables(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_THREADS (
                $COL_ID TEXT PRIMARY KEY,
                $COL_PACKAGE_NAME TEXT NOT NULL,
                $COL_APP_NAME TEXT NOT NULL,
                $COL_CONTACT_NAME TEXT NOT NULL,
                $COL_IS_GROUP INTEGER NOT NULL DEFAULT 0,
                $COL_LAST_MESSAGE_PREVIEW TEXT NOT NULL DEFAULT '',
                $COL_LAST_TIMESTAMP INTEGER NOT NULL DEFAULT 0,
                $COL_UNREAD_COUNT INTEGER NOT NULL DEFAULT 0,
                $COL_PREFERRED_STYLE TEXT,
                $COL_ASSIGNED_AGENT_ID TEXT,
                $COL_CONTACT_NOTES TEXT NOT NULL DEFAULT '',
                $COL_IS_VIP INTEGER NOT NULL DEFAULT 0,
                $COL_IS_BLOCKED INTEGER NOT NULL DEFAULT 0,
                $COL_REPLY_MODE TEXT NOT NULL DEFAULT 'DEFAULT'
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_MESSAGES (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_THREAD_ID TEXT NOT NULL,
                $COL_SENDER_NAME TEXT NOT NULL,
                $COL_IS_INCOMING INTEGER NOT NULL,
                $COL_IS_AI_GENERATED INTEGER NOT NULL DEFAULT 0,
                $COL_AGENT_ID TEXT,
                $COL_AGENT_NAME TEXT,
                $COL_TEXT TEXT NOT NULL,
                $COL_TIMESTAMP INTEGER NOT NULL,
                $COL_DELIVERY_STATUS TEXT NOT NULL DEFAULT 'RECEIVED',
                FOREIGN KEY($COL_THREAD_ID) REFERENCES $TABLE_THREADS($COL_ID) ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_AGENTS (
                $COL_ID TEXT PRIMARY KEY,
                $COL_NAME TEXT NOT NULL,
                $COL_EMOJI TEXT NOT NULL,
                $COL_ROLE_SUMMARY TEXT NOT NULL,
                $COL_SYSTEM_PROMPT TEXT NOT NULL,
                $COL_REPLY_STYLE TEXT NOT NULL,
                $COL_CUSTOM_STYLE_NOTE TEXT NOT NULL DEFAULT '',
                $COL_AUTO_SEND INTEGER NOT NULL DEFAULT 0,
                $COL_ENABLED INTEGER NOT NULL DEFAULT 1,
                $COL_TARGET_PACKAGES_CSV TEXT NOT NULL DEFAULT '',
                $COL_CONTACT_FILTER_CSV TEXT NOT NULL DEFAULT '',
                $COL_TRIGGER_KEYWORDS_CSV TEXT NOT NULL DEFAULT '',
                $COL_IS_BUILT_IN INTEGER NOT NULL DEFAULT 0,
                $COL_CREATED_AT INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_PENDING_DRAFTS (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_THREAD_ID TEXT NOT NULL,
                $COL_PACKAGE_NAME TEXT NOT NULL,
                $COL_APP_NAME TEXT NOT NULL,
                $COL_CONTACT_NAME TEXT NOT NULL,
                $COL_INCOMING_MESSAGE TEXT NOT NULL,
                $COL_AGENT_ID TEXT NOT NULL,
                $COL_AGENT_NAME TEXT NOT NULL,
                $COL_PRIMARY_DRAFT TEXT NOT NULL,
                $COL_ALT_FRIEND_DRAFT TEXT NOT NULL,
                $COL_ALT_CHILL_DRAFT TEXT NOT NULL,
                $COL_ALT_POLITE_DRAFT TEXT NOT NULL,
                $COL_CREATED_AT INTEGER NOT NULL,
                $COL_STATUS TEXT NOT NULL DEFAULT 'PENDING',
                FOREIGN KEY($COL_THREAD_ID) REFERENCES $TABLE_THREADS($COL_ID) ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_FRIEND_CHATS (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_SESSION_KEY TEXT NOT NULL,
                $COL_AGENT_ID TEXT NOT NULL,
                $COL_AGENT_NAME TEXT NOT NULL,
                $COL_IS_USER INTEGER NOT NULL,
                $COL_TEXT TEXT NOT NULL,
                $COL_REFERENCED_THREAD_ID TEXT,
                $COL_TIMESTAMP INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_CONNECTED_APPS (
                $COL_PACKAGE_NAME TEXT PRIMARY KEY,
                $COL_DISPLAY_NAME TEXT NOT NULL,
                $COL_CATEGORY TEXT NOT NULL,
                $COL_ENABLED INTEGER NOT NULL DEFAULT 0,
                $COL_IS_CUSTOM INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_FOLLOW_UPS (
                $COL_ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $COL_THREAD_ID TEXT NOT NULL,
                $COL_CONTACT_NAME TEXT NOT NULL,
                $COL_APP_NAME TEXT NOT NULL,
                $COL_SUMMARY TEXT NOT NULL,
                $COL_SOURCE_TEXT TEXT NOT NULL,
                $COL_COMPLETED INTEGER NOT NULL DEFAULT 0,
                $COL_CREATED_AT INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS $TABLE_VOICE_MACROS (
                $COL_ID TEXT PRIMARY KEY,
                $COL_TRIGGER_PHRASE TEXT NOT NULL,
                $COL_TITLE TEXT NOT NULL,
                $COL_ACTIONS_CSV TEXT NOT NULL
            )
            """.trimIndent()
        )
    }

    private fun createIndexes(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_threads_last_ts ON $TABLE_THREADS($COL_LAST_TIMESTAMP DESC)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_messages_thread_ts ON $TABLE_MESSAGES($COL_THREAD_ID, $COL_TIMESTAMP, $COL_ID)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_messages_ts ON $TABLE_MESSAGES($COL_TIMESTAMP)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_drafts_thread_id ON $TABLE_PENDING_DRAFTS($COL_THREAD_ID)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_drafts_status_ts ON $TABLE_PENDING_DRAFTS($COL_STATUS, $COL_CREATED_AT DESC)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_friend_chats_session_ts ON $TABLE_FRIEND_CHATS($COL_SESSION_KEY, $COL_TIMESTAMP, $COL_ID)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_friend_chats_thread ON $TABLE_FRIEND_CHATS($COL_REFERENCED_THREAD_ID)"
        )
        db.execSQL(
            "CREATE INDEX IF NOT EXISTS idx_follow_ups_completed_ts ON $TABLE_FOLLOW_UPS($COL_COMPLETED, $COL_CREATED_AT DESC)"
        )
    }

    private fun seedBuiltInData(db: SQLiteDatabase) {
        for (agent in builtInAgents()) {
            db.insertWithOnConflict(
                TABLE_AGENTS,
                null,
                agentToContentValues(agent),
                SQLiteDatabase.CONFLICT_IGNORE
            )
        }

        for (app in ConnectedAppsCatalog.defaults()) {
            db.insertWithOnConflict(
                TABLE_CONNECTED_APPS,
                null,
                connectedAppToContentValues(app),
                SQLiteDatabase.CONFLICT_IGNORE
            )
        }
    }

    private fun seedDefaultVoiceMacros(db: SQLiteDatabase) {
        for (macro in builtInVoiceMacros()) {
            db.insertWithOnConflict(
                TABLE_VOICE_MACROS,
                null,
                voiceMacroToContentValues(macro),
                SQLiteDatabase.CONFLICT_IGNORE
            )
        }
    }

    companion object {
        const val DATABASE_NAME = "friendpulse.db"
        const val DATABASE_VERSION = 3

        const val TABLE_THREADS = "threads"
        const val TABLE_MESSAGES = "messages"
        const val TABLE_AGENTS = "agents"
        const val TABLE_PENDING_DRAFTS = "pending_drafts"
        const val TABLE_FRIEND_CHATS = "friend_chats"
        const val TABLE_CONNECTED_APPS = "connected_apps"
        const val TABLE_FOLLOW_UPS = "follow_ups"
        const val TABLE_VOICE_MACROS = "voice_macros"

        const val COL_ID = "id"
        const val COL_PACKAGE_NAME = "package_name"
        const val COL_APP_NAME = "app_name"
        const val COL_CONTACT_NAME = "contact_name"
        const val COL_IS_GROUP = "is_group"
        const val COL_LAST_MESSAGE_PREVIEW = "last_message_preview"
        const val COL_LAST_TIMESTAMP = "last_timestamp"
        const val COL_UNREAD_COUNT = "unread_count"
        const val COL_PREFERRED_STYLE = "preferred_style"
        const val COL_ASSIGNED_AGENT_ID = "assigned_agent_id"
        const val COL_CONTACT_NOTES = "contact_notes"
        const val COL_IS_VIP = "is_vip"
        const val COL_IS_BLOCKED = "is_blocked"
        const val COL_REPLY_MODE = "reply_mode"

        const val COL_THREAD_ID = "thread_id"
        const val COL_SENDER_NAME = "sender_name"
        const val COL_IS_INCOMING = "is_incoming"
        const val COL_IS_AI_GENERATED = "is_ai_generated"
        const val COL_AGENT_ID = "agent_id"
        const val COL_AGENT_NAME = "agent_name"
        const val COL_TEXT = "text"
        const val COL_TIMESTAMP = "timestamp"
        const val COL_DELIVERY_STATUS = "delivery_status"

        const val COL_NAME = "name"
        const val COL_EMOJI = "emoji"
        const val COL_ROLE_SUMMARY = "role_summary"
        const val COL_SYSTEM_PROMPT = "system_prompt"
        const val COL_REPLY_STYLE = "reply_style"
        const val COL_CUSTOM_STYLE_NOTE = "custom_style_note"
        const val COL_AUTO_SEND = "auto_send"
        const val COL_ENABLED = "enabled"
        const val COL_TARGET_PACKAGES_CSV = "target_packages_csv"
        const val COL_CONTACT_FILTER_CSV = "contact_filter_csv"
        const val COL_TRIGGER_KEYWORDS_CSV = "trigger_keywords_csv"
        const val COL_IS_BUILT_IN = "is_built_in"
        const val COL_CREATED_AT = "created_at"

        const val COL_INCOMING_MESSAGE = "incoming_message"
        const val COL_PRIMARY_DRAFT = "primary_draft"
        const val COL_ALT_FRIEND_DRAFT = "alt_friend_draft"
        const val COL_ALT_CHILL_DRAFT = "alt_chill_draft"
        const val COL_ALT_POLITE_DRAFT = "alt_polite_draft"
        const val COL_STATUS = "status"

        const val COL_SESSION_KEY = "session_key"
        const val COL_IS_USER = "is_user"
        const val COL_REFERENCED_THREAD_ID = "referenced_thread_id"

        const val COL_DISPLAY_NAME = "display_name"
        const val COL_CATEGORY = "category"
        const val COL_IS_CUSTOM = "is_custom"

        const val COL_SUMMARY = "summary"
        const val COL_SOURCE_TEXT = "source_text"
        const val COL_COMPLETED = "completed"

        const val COL_TRIGGER_PHRASE = "trigger_phrase"
        const val COL_TITLE = "title"
        const val COL_ACTIONS_CSV = "actions_csv"

        fun builtInVoiceMacros(): List<VoiceMacro> = listOf(
            VoiceMacro(
                id = "macro_morning",
                triggerPhrase = "morning routine",
                title = "Morning Routine",
                actionsCsv = "CATCH_UP,NEWS,REPORT"
            ),
            VoiceMacro(
                id = "macro_night",
                triggerPhrase = "night check",
                title = "Night Check",
                actionsCsv = "CATCH_UP,REPORT"
            )
        )

        fun builtInAgents(): List<AiAgent> = listOf(
            AiAgent(
                id = "agent_buddy",
                name = "Buddy",
                emoji = "😊",
                roleSummary = "Warm, supportive everyday friend",
                systemPrompt = "You are Buddy, a warm, caring, and natural friend. Reply like a thoughtful human text message, remember recent conversation history, and keep replies concise and friendly.",
                replyStyle = ReplyStyle.FRIEND,
                customStyleNote = "",
                autoSend = true,
                enabled = true,
                isBuiltIn = true,
                createdAt = 1_000L
            ),
            AiAgent(
                id = "agent_work",
                name = "Work Shield",
                emoji = "💼",
                roleSummary = "Respectful, concise replies for work, boss, and clients",
                systemPrompt = "You are Work Shield, a calm and courteous assistant for work, managers, and clients. Write respectful, concise, and clear drafts without making risky commitments.",
                replyStyle = ReplyStyle.POLITE,
                customStyleNote = "",
                autoSend = false,
                enabled = true,
                isBuiltIn = true,
                createdAt = 2_000L
            ),
            AiAgent(
                id = "agent_focus",
                name = "Focus Guard",
                emoji = "🌙",
                roleSummary = "Polite busy and BRB updates while you focus or rest",
                systemPrompt = "You are Focus Guard. Send a brief, polite heads-up letting the sender know you are currently busy or away and will follow up properly soon.",
                replyStyle = ReplyStyle.BUSY,
                customStyleNote = "",
                autoSend = true,
                enabled = true,
                isBuiltIn = true,
                createdAt = 3_000L
            ),
            AiAgent(
                id = "agent_witty",
                name = "Banter Pal",
                emoji = "⚡",
                roleSummary = "Playful friendly jokes and quick lighthearted banter",
                systemPrompt = "You are Banter Pal, an upbeat and witty friend. Respond with warm humor, clever playful banter, and natural casual energy.",
                replyStyle = ReplyStyle.WITTY,
                customStyleNote = "",
                autoSend = true,
                enabled = true,
                isBuiltIn = true,
                createdAt = 4_000L
            )
        )

        internal fun agentToContentValues(agent: AiAgent): ContentValues = ContentValues().apply {
            put(COL_ID, agent.id)
            put(COL_NAME, agent.name)
            put(COL_EMOJI, agent.emoji)
            put(COL_ROLE_SUMMARY, agent.roleSummary)
            put(COL_SYSTEM_PROMPT, agent.systemPrompt)
            put(COL_REPLY_STYLE, agent.replyStyle.name)
            put(COL_CUSTOM_STYLE_NOTE, agent.customStyleNote)
            put(COL_AUTO_SEND, if (agent.autoSend) 1 else 0)
            put(COL_ENABLED, if (agent.enabled) 1 else 0)
            put(COL_TARGET_PACKAGES_CSV, agent.targetPackagesCsv)
            put(COL_CONTACT_FILTER_CSV, agent.contactFilterCsv)
            put(COL_TRIGGER_KEYWORDS_CSV, agent.triggerKeywordsCsv)
            put(COL_IS_BUILT_IN, if (agent.isBuiltIn) 1 else 0)
            put(COL_CREATED_AT, agent.createdAt)
        }

        internal fun connectedAppToContentValues(app: ConnectedApp): ContentValues =
            ContentValues().apply {
                put(COL_PACKAGE_NAME, app.packageName)
                put(COL_DISPLAY_NAME, app.displayName)
                put(COL_CATEGORY, app.category)
                put(COL_ENABLED, if (app.enabled) 1 else 0)
                put(COL_IS_CUSTOM, if (app.isCustom) 1 else 0)
            }

        internal fun voiceMacroToContentValues(macro: VoiceMacro): ContentValues =
            ContentValues().apply {
                put(COL_ID, macro.id)
                put(COL_TRIGGER_PHRASE, macro.triggerPhrase)
                put(COL_TITLE, macro.title)
                put(COL_ACTIONS_CSV, macro.actionsCsv)
            }
    }
}
