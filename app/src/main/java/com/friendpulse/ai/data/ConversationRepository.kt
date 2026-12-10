package com.friendpulse.ai.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_ACTIONS_CSV
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_AGENT_ID
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_AGENT_NAME
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_ALT_CHILL_DRAFT
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_ALT_FRIEND_DRAFT
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_ALT_POLITE_DRAFT
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_APP_NAME
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_ASSIGNED_AGENT_ID
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_AUTO_SEND
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_CATEGORY
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_COMPLETED
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_CONTACT_FILTER_CSV
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_CONTACT_NAME
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_CONTACT_NOTES
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_CREATED_AT
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_CUSTOM_STYLE_NOTE
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_DELIVERY_STATUS
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_DISPLAY_NAME
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_EMOJI
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_ENABLED
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_ID
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_INCOMING_MESSAGE
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_IS_AI_GENERATED
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_IS_BLOCKED
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_IS_BUILT_IN
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_IS_CUSTOM
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_IS_GROUP
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_IS_INCOMING
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_IS_USER
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_IS_VIP
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_LAST_MESSAGE_PREVIEW
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_LAST_TIMESTAMP
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_NAME
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_PACKAGE_NAME
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_PREFERRED_STYLE
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_PRIMARY_DRAFT
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_REFERENCED_THREAD_ID
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_REPLY_MODE
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_REPLY_STYLE
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_ROLE_SUMMARY
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_SENDER_NAME
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_SESSION_KEY
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_SOURCE_TEXT
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_STATUS
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_SUMMARY
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_SYSTEM_PROMPT
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_TARGET_PACKAGES_CSV
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_TEXT
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_THREAD_ID
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_TIMESTAMP
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_TITLE
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_TRIGGER_KEYWORDS_CSV
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_TRIGGER_PHRASE
import com.friendpulse.ai.data.DatabaseHelper.Companion.COL_UNREAD_COUNT
import com.friendpulse.ai.data.DatabaseHelper.Companion.TABLE_AGENTS
import com.friendpulse.ai.data.DatabaseHelper.Companion.TABLE_CONNECTED_APPS
import com.friendpulse.ai.data.DatabaseHelper.Companion.TABLE_FOLLOW_UPS
import com.friendpulse.ai.data.DatabaseHelper.Companion.TABLE_FRIEND_CHATS
import com.friendpulse.ai.data.DatabaseHelper.Companion.TABLE_MESSAGES
import com.friendpulse.ai.data.DatabaseHelper.Companion.TABLE_PENDING_DRAFTS
import com.friendpulse.ai.data.DatabaseHelper.Companion.TABLE_THREADS
import com.friendpulse.ai.data.DatabaseHelper.Companion.TABLE_VOICE_MACROS
import com.friendpulse.ai.model.AiAgent
import com.friendpulse.ai.model.AppSettings
import com.friendpulse.ai.model.AutomationStats
import com.friendpulse.ai.model.ChatMessage
import com.friendpulse.ai.model.ConnectedApp
import com.friendpulse.ai.model.ContactReplyMode
import com.friendpulse.ai.model.ConversationThread
import com.friendpulse.ai.model.EmojiLevel
import com.friendpulse.ai.model.FollowUpReminder
import com.friendpulse.ai.model.FriendChatEntry
import com.friendpulse.ai.model.PendingDraft
import com.friendpulse.ai.model.ReplyLanguageMode
import com.friendpulse.ai.model.ReplyLength
import com.friendpulse.ai.model.ReplyReportItem
import com.friendpulse.ai.model.ReplyStyle
import com.friendpulse.ai.model.VoiceMacro
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject

/**
 * Thread-safe SQLite repository exposing reactive change ticks for Compose and background services.
 */
class ConversationRepository(private val dbHelper: DatabaseHelper) {

    constructor(context: Context) : this(DatabaseHelper(context.applicationContext ?: context))

    private val dbLock = Any()
    private val dataVersion = MutableStateFlow(0L)

    init {
        synchronized(dbLock) {
            dbHelper.ensureSeeded()
        }
    }

    fun observeDataVersion(): StateFlow<Long> = dataVersion.asStateFlow()

    fun getAllThreads(): List<ConversationThread> = synchronized(dbLock) {
        val db = dbHelper.readableDatabase
        val results = mutableListOf<ConversationThread>()
        db.query(
            TABLE_THREADS,
            null,
            null,
            null,
            null,
            null,
            "$COL_LAST_TIMESTAMP DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                results.add(cursorToThread(cursor))
            }
        }
        results
    }

    fun getThread(threadId: String): ConversationThread? = synchronized(dbLock) {
        getThreadLocked(dbHelper.readableDatabase, threadId)
    }

    fun upsertThread(thread: ConversationThread) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            upsertThreadLocked(db, thread)
        }
        bumpVersion()
    }

    fun updateThreadPreferences(
        threadId: String,
        preferredStyle: ReplyStyle?,
        assignedAgentId: String?
    ) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            val values = ContentValues().apply {
                if (preferredStyle != null) {
                    put(COL_PREFERRED_STYLE, preferredStyle.name)
                } else {
                    putNull(COL_PREFERRED_STYLE)
                }
                if (!assignedAgentId.isNullOrBlank()) {
                    put(COL_ASSIGNED_AGENT_ID, assignedAgentId)
                } else {
                    putNull(COL_ASSIGNED_AGENT_ID)
                }
            }
            db.update(TABLE_THREADS, values, "$COL_ID = ?", arrayOf(threadId))
        }
        bumpVersion()
    }

    fun updateThreadContactMeta(
        threadId: String,
        contactNotes: String,
        isVip: Boolean,
        isBlocked: Boolean
    ) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            val values = ContentValues().apply {
                put(COL_CONTACT_NOTES, contactNotes.trim())
                put(COL_IS_VIP, if (isVip) 1 else 0)
                put(COL_IS_BLOCKED, if (isBlocked) 1 else 0)
            }
            db.update(TABLE_THREADS, values, "$COL_ID = ?", arrayOf(threadId))
        }
        bumpVersion()
    }

    fun updateThreadReplyMode(threadId: String, replyMode: ContactReplyMode) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            val values = ContentValues().apply {
                put(COL_REPLY_MODE, replyMode.name)
            }
            db.update(TABLE_THREADS, values, "$COL_ID = ?", arrayOf(threadId))
        }
        bumpVersion()
    }

    fun clearThreadUnread(threadId: String) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            val values = ContentValues().apply {
                put(COL_UNREAD_COUNT, 0)
            }
            db.update(TABLE_THREADS, values, "$COL_ID = ?", arrayOf(threadId))
        }
        bumpVersion()
    }

    fun getMessagesForThread(threadId: String, limit: Int = 50): List<ChatMessage> =
        synchronized(dbLock) {
            val safeLimit = limit.coerceAtLeast(1)
            val db = dbHelper.readableDatabase
            val descending = mutableListOf<ChatMessage>()
            db.query(
                TABLE_MESSAGES,
                null,
                "$COL_THREAD_ID = ?",
                arrayOf(threadId),
                null,
                null,
                "$COL_TIMESTAMP DESC, $COL_ID DESC",
                safeLimit.toString()
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    descending.add(cursorToMessage(cursor))
                }
            }
            descending.reversed()
        }

    fun insertMessageAndUpdateThread(
        thread: ConversationThread,
        message: ChatMessage
    ): Long {
        val insertedId = synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            db.beginTransaction()
            try {
                val existing = getThreadLocked(db, thread.id)
                val mergedThread = if (existing == null) {
                    val initialPreview = thread.lastMessagePreview.ifBlank { message.text }.take(160)
                    val initialTimestamp = maxOf(thread.lastTimestamp, message.timestamp)
                    thread.copy(
                        lastMessagePreview = initialPreview,
                        lastTimestamp = initialTimestamp
                    )
                } else {
                    val latestTimestamp = maxOf(existing.lastTimestamp, thread.lastTimestamp, message.timestamp)
                    val previewCandidate = thread.lastMessagePreview.ifBlank { message.text }.take(160)
                    val updatedPreview = if (message.timestamp >= existing.lastTimestamp ||
                        thread.lastTimestamp >= existing.lastTimestamp
                    ) {
                        previewCandidate.ifBlank { existing.lastMessagePreview }
                    } else {
                        existing.lastMessagePreview
                    }
                    val updatedUnread = if (message.isIncoming) {
                        if (thread.unreadCount > 0) {
                            maxOf(existing.unreadCount + 1, thread.unreadCount)
                        } else {
                            existing.unreadCount
                        }
                    } else {
                        0
                    }
                    existing.copy(
                        packageName = thread.packageName.ifBlank { existing.packageName },
                        appName = thread.appName.ifBlank { existing.appName },
                        contactName = thread.contactName.ifBlank { existing.contactName },
                        isGroup = thread.isGroup,
                        lastMessagePreview = updatedPreview,
                        lastTimestamp = latestTimestamp,
                        unreadCount = updatedUnread,
                        preferredStyle = thread.preferredStyle ?: existing.preferredStyle,
                        assignedAgentId = thread.assignedAgentId ?: existing.assignedAgentId,
                        contactNotes = thread.contactNotes.ifBlank { existing.contactNotes },
                        isVip = thread.isVip || existing.isVip,
                        isBlocked = thread.isBlocked || existing.isBlocked,
                        replyMode = if (thread.replyMode != ContactReplyMode.DEFAULT) {
                            thread.replyMode
                        } else {
                            existing.replyMode
                        }
                    )
                }

                upsertThreadLocked(db, mergedThread)
                val normalizedMessage = if (message.threadId == mergedThread.id) {
                    message
                } else {
                    message.copy(threadId = mergedThread.id)
                }
                val id = db.insertOrThrow(TABLE_MESSAGES, null, messageToContentValues(normalizedMessage))
                db.setTransactionSuccessful()
                id
            } finally {
                db.endTransaction()
            }
        }
        bumpVersion()
        return insertedId
    }

    fun getAllAgents(): List<AiAgent> = synchronized(dbLock) {
        val db = dbHelper.readableDatabase
        val results = mutableListOf<AiAgent>()
        db.query(
            TABLE_AGENTS,
            null,
            null,
            null,
            null,
            null,
            "$COL_IS_BUILT_IN DESC, $COL_CREATED_AT ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                results.add(cursorToAgent(cursor))
            }
        }
        results
    }

    fun getAgent(agentId: String): AiAgent? = synchronized(dbLock) {
        getAgentLocked(dbHelper.readableDatabase, agentId)
    }

    fun saveAgent(agent: AiAgent) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            val values = DatabaseHelper.agentToContentValues(agent)
            val updated = db.update(TABLE_AGENTS, values, "$COL_ID = ?", arrayOf(agent.id))
            if (updated == 0) {
                db.insertOrThrow(TABLE_AGENTS, null, values)
            }
        }
        bumpVersion()
    }

    fun deleteAgent(agentId: String) {
        val changed = synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            val existing = getAgentLocked(db, agentId) ?: return@synchronized false
            db.beginTransaction()
            try {
                if (existing.isBuiltIn) {
                    val builtInDefault = DatabaseHelper.builtInAgents()
                        .firstOrNull { it.id == agentId }
                    if (builtInDefault != null) {
                        db.update(
                            TABLE_AGENTS,
                            DatabaseHelper.agentToContentValues(builtInDefault),
                            "$COL_ID = ?",
                            arrayOf(agentId)
                        )
                    }
                } else {
                    val clearValues = ContentValues().apply { putNull(COL_ASSIGNED_AGENT_ID) }
                    db.update(
                        TABLE_THREADS,
                        clearValues,
                        "$COL_ASSIGNED_AGENT_ID = ?",
                        arrayOf(agentId)
                    )
                    db.delete(TABLE_AGENTS, "$COL_ID = ?", arrayOf(agentId))
                }
                db.setTransactionSuccessful()
                true
            } finally {
                db.endTransaction()
            }
        }
        if (changed) bumpVersion()
    }

    fun getPendingDrafts(): List<PendingDraft> = synchronized(dbLock) {
        val db = dbHelper.readableDatabase
        val results = mutableListOf<PendingDraft>()
        db.query(
            TABLE_PENDING_DRAFTS,
            null,
            "$COL_STATUS = ?",
            arrayOf(STATUS_PENDING),
            null,
            null,
            "$COL_CREATED_AT DESC, $COL_ID DESC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                results.add(cursorToDraft(cursor))
            }
        }
        results
    }

    fun insertPendingDraft(draft: PendingDraft): Long {
        val insertedId = synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            db.beginTransaction()
            try {
                if (getThreadLocked(db, draft.threadId) == null) {
                    upsertThreadLocked(
                        db,
                        ConversationThread(
                            id = draft.threadId,
                            packageName = draft.packageName,
                            appName = draft.appName,
                            contactName = draft.contactName,
                            lastMessagePreview = draft.incomingMessage.take(160),
                            lastTimestamp = draft.createdAt,
                            unreadCount = 1,
                            assignedAgentId = draft.agentId
                        )
                    )
                }
                val id = db.insertOrThrow(TABLE_PENDING_DRAFTS, null, draftToContentValues(draft))
                db.setTransactionSuccessful()
                id
            } finally {
                db.endTransaction()
            }
        }
        bumpVersion()
        return insertedId
    }

    fun updateDraftStatus(draftId: Long, status: String) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            val values = ContentValues().apply {
                put(COL_STATUS, status)
            }
            db.update(TABLE_PENDING_DRAFTS, values, "$COL_ID = ?", arrayOf(draftId.toString()))
        }
        bumpVersion()
    }

    fun getFriendChatEntries(sessionKey: String, limit: Int = 60): List<FriendChatEntry> =
        synchronized(dbLock) {
            val safeLimit = limit.coerceAtLeast(1)
            val db = dbHelper.readableDatabase
            val descending = mutableListOf<FriendChatEntry>()
            db.query(
                TABLE_FRIEND_CHATS,
                null,
                "$COL_SESSION_KEY = ?",
                arrayOf(sessionKey),
                null,
                null,
                "$COL_TIMESTAMP DESC, $COL_ID DESC",
                safeLimit.toString()
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    descending.add(cursorToFriendChatEntry(cursor))
                }
            }
            descending.reversed()
        }

    fun insertFriendChatEntry(entry: FriendChatEntry): Long {
        val insertedId = synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            db.insertOrThrow(TABLE_FRIEND_CHATS, null, friendChatToContentValues(entry))
        }
        bumpVersion()
        return insertedId
    }

    fun clearFriendChat(sessionKey: String) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            db.delete(TABLE_FRIEND_CHATS, "$COL_SESSION_KEY = ?", arrayOf(sessionKey))
        }
        bumpVersion()
    }

    fun getConnectedApps(): List<ConnectedApp> = synchronized(dbLock) {
        val db = dbHelper.readableDatabase
        val results = mutableListOf<ConnectedApp>()
        db.query(
            TABLE_CONNECTED_APPS,
            null,
            null,
            null,
            null,
            null,
            "$COL_IS_CUSTOM ASC, $COL_DISPLAY_NAME ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                results.add(cursorToConnectedApp(cursor))
            }
        }
        results
    }

    fun setAppEnabled(packageName: String, enabled: Boolean) {
        val normalized = packageName.trim()
        if (normalized.isEmpty()) return

        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            val values = ContentValues().apply {
                put(COL_ENABLED, if (enabled) 1 else 0)
            }
            val updated = db.update(
                TABLE_CONNECTED_APPS,
                values,
                "$COL_PACKAGE_NAME = ?",
                arrayOf(normalized)
            )
            if (updated == 0) {
                val catalogMatch = ConnectedAppsCatalog.defaults()
                    .firstOrNull { it.packageName.equals(normalized, ignoreCase = true) }
                val appToInsert = catalogMatch?.copy(enabled = enabled) ?: ConnectedApp(
                    packageName = normalized,
                    displayName = ConnectedAppsCatalog.displayNameForPackage(normalized),
                    category = "Custom",
                    enabled = enabled,
                    isCustom = true
                )
                db.insertWithOnConflict(
                    TABLE_CONNECTED_APPS,
                    null,
                    DatabaseHelper.connectedAppToContentValues(appToInsert),
                    SQLiteDatabase.CONFLICT_IGNORE
                )
            }
        }
        bumpVersion()
    }

    fun addCustomApp(packageName: String, displayName: String) {
        val normalizedPkg = packageName.trim()
        if (normalizedPkg.isEmpty()) return

        val resolvedName = displayName.trim().ifEmpty {
            ConnectedAppsCatalog.displayNameForPackage(normalizedPkg)
        }

        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            val updateValues = ContentValues().apply {
                put(COL_DISPLAY_NAME, resolvedName)
                put(COL_ENABLED, 1)
            }
            val updated = db.update(
                TABLE_CONNECTED_APPS,
                updateValues,
                "$COL_PACKAGE_NAME = ?",
                arrayOf(normalizedPkg)
            )
            if (updated == 0) {
                val customApp = ConnectedApp(
                    packageName = normalizedPkg,
                    displayName = resolvedName,
                    category = "Custom",
                    enabled = true,
                    isCustom = true
                )
                db.insertOrThrow(
                    TABLE_CONNECTED_APPS,
                    null,
                    DatabaseHelper.connectedAppToContentValues(customApp)
                )
            }
        }
        bumpVersion()
    }

    fun getStats(): AutomationStats = synchronized(dbLock) {
        val db = dbHelper.readableDatabase
        AutomationStats(
            totalThreads = queryCount(db, "SELECT COUNT(*) FROM $TABLE_THREADS"),
            totalMessages = queryCount(db, "SELECT COUNT(*) FROM $TABLE_MESSAGES"),
            totalAutoReplies = queryCount(
                db,
                "SELECT COUNT(*) FROM $TABLE_MESSAGES WHERE $COL_IS_AI_GENERATED = 1 AND $COL_IS_INCOMING = 0"
            ),
            pendingDrafts = queryCount(
                db,
                "SELECT COUNT(*) FROM $TABLE_PENDING_DRAFTS WHERE $COL_STATUS = ?",
                arrayOf(STATUS_PENDING)
            )
        )
    }

    fun getRecentReplyReportItems(sinceMs: Long, limit: Int = 20): List<ReplyReportItem> =
        synchronized(dbLock) {
            val safeLimit = limit.coerceAtLeast(1)
            val db = dbHelper.readableDatabase
            val sql = """
                SELECT
                    m.$COL_THREAD_ID AS thread_id,
                    t.$COL_CONTACT_NAME AS contact_name,
                    t.$COL_APP_NAME AS app_name,
                    COALESCE(NULLIF(m.$COL_AGENT_NAME, ''), NULLIF(m.$COL_SENDER_NAME, ''), 'You') AS agent_name,
                    m.$COL_TEXT AS reply_text,
                    COALESCE(
                        (
                            SELECT prev.$COL_TEXT
                            FROM $TABLE_MESSAGES prev
                            WHERE prev.$COL_THREAD_ID = m.$COL_THREAD_ID
                              AND prev.$COL_IS_INCOMING = 1
                              AND prev.$COL_TIMESTAMP <= m.$COL_TIMESTAMP
                            ORDER BY prev.$COL_TIMESTAMP DESC, prev.$COL_ID DESC
                            LIMIT 1
                        ),
                        ''
                    ) AS incoming_preview,
                    m.$COL_DELIVERY_STATUS AS delivery_status,
                    m.$COL_TIMESTAMP AS timestamp
                FROM $TABLE_MESSAGES m
                INNER JOIN $TABLE_THREADS t ON m.$COL_THREAD_ID = t.$COL_ID
                WHERE m.$COL_IS_INCOMING = 0
                  AND m.$COL_DELIVERY_STATUS IN ('AUTO_SENT', 'SENT', 'LOGGED_LOCAL')
                  AND m.$COL_TIMESTAMP >= ?
                ORDER BY m.$COL_TIMESTAMP DESC, m.$COL_ID DESC
                LIMIT $safeLimit
            """.trimIndent()
            val items = mutableListOf<ReplyReportItem>()
            db.rawQuery(sql, arrayOf(sinceMs.toString())).use { cursor ->
                while (cursor.moveToNext()) {
                    items.add(
                        ReplyReportItem(
                            threadId = cursor.reqString("thread_id"),
                            contactName = cursor.reqString("contact_name"),
                            appName = cursor.reqString("app_name"),
                            agentName = cursor.reqString("agent_name", "You"),
                            replyText = cursor.reqString("reply_text"),
                            incomingPreview = cursor.reqString("incoming_preview"),
                            deliveryStatus = cursor.reqString("delivery_status"),
                            timestamp = cursor.reqLong("timestamp")
                        )
                    )
                }
            }
            items
        }

    fun getFollowUps(includeCompleted: Boolean = false): List<FollowUpReminder> =
        synchronized(dbLock) {
            val db = dbHelper.readableDatabase
            val selection = if (includeCompleted) null else "$COL_COMPLETED = 0"
            val orderBy = if (includeCompleted) {
                "$COL_COMPLETED ASC, $COL_CREATED_AT DESC, $COL_ID DESC"
            } else {
                "$COL_CREATED_AT DESC, $COL_ID DESC"
            }
            val results = mutableListOf<FollowUpReminder>()
            db.query(
                TABLE_FOLLOW_UPS,
                null,
                selection,
                null,
                null,
                null,
                orderBy
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    results.add(cursorToFollowUp(cursor))
                }
            }
            results
        }

    fun insertFollowUp(reminder: FollowUpReminder): Long {
        val insertedId = synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            val cleanSummary = reminder.summary.trim()
            if (cleanSummary.isBlank()) return@synchronized -1L
            db.query(
                TABLE_FOLLOW_UPS,
                arrayOf(COL_ID),
                "$COL_THREAD_ID = ? AND $COL_SUMMARY = ? AND $COL_COMPLETED = 0",
                arrayOf(reminder.threadId, cleanSummary),
                null,
                null,
                null,
                "1"
            ).use { cursor ->
                if (cursor.moveToFirst()) {
                    return@synchronized cursor.reqLong(COL_ID)
                }
            }
            db.insertOrThrow(
                TABLE_FOLLOW_UPS,
                null,
                followUpToContentValues(reminder.copy(summary = cleanSummary))
            )
        }
        if (insertedId > 0L) bumpVersion()
        return insertedId
    }

    fun markFollowUpDone(id: Long, completed: Boolean) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            val values = ContentValues().apply {
                put(COL_COMPLETED, if (completed) 1 else 0)
            }
            db.update(TABLE_FOLLOW_UPS, values, "$COL_ID = ?", arrayOf(id.toString()))
        }
        bumpVersion()
    }

    fun deleteFollowUp(id: Long) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            db.delete(TABLE_FOLLOW_UPS, "$COL_ID = ?", arrayOf(id.toString()))
        }
        bumpVersion()
    }

    fun getVoiceMacros(): List<VoiceMacro> = synchronized(dbLock) {
        val db = dbHelper.readableDatabase
        val results = mutableListOf<VoiceMacro>()
        db.query(
            TABLE_VOICE_MACROS,
            null,
            null,
            null,
            null,
            null,
            "$COL_TITLE ASC"
        ).use { cursor ->
            while (cursor.moveToNext()) {
                results.add(cursorToVoiceMacro(cursor))
            }
        }
        results
    }

    fun saveVoiceMacro(macro: VoiceMacro) {
        val normalizedId = macro.id.trim().ifEmpty { "macro_${System.currentTimeMillis()}" }
        val normalized = macro.copy(
            id = normalizedId,
            triggerPhrase = macro.triggerPhrase.trim(),
            title = macro.title.trim().ifEmpty { macro.triggerPhrase.trim() },
            actionsCsv = macro.actionsCsv.trim()
        )
        if (normalized.triggerPhrase.isEmpty()) return

        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            val values = DatabaseHelper.voiceMacroToContentValues(normalized)
            val updated = db.update(TABLE_VOICE_MACROS, values, "$COL_ID = ?", arrayOf(normalizedId))
            if (updated == 0) {
                db.insertOrThrow(TABLE_VOICE_MACROS, null, values)
            }
        }
        bumpVersion()
    }

    fun deleteVoiceMacro(id: String) {
        synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            db.delete(TABLE_VOICE_MACROS, "$COL_ID = ?", arrayOf(id))
        }
        bumpVersion()
    }

    fun exportBackupJson(settings: AppSettings): String {
        val agentsSnapshot: List<AiAgent>
        val threadsSnapshot: List<ConversationThread>
        val macrosSnapshot: List<VoiceMacro>
        synchronized(dbLock) {
            val db = dbHelper.readableDatabase
            agentsSnapshot = mutableListOf<AiAgent>().apply {
                db.query(
                    TABLE_AGENTS,
                    null,
                    "$COL_IS_BUILT_IN = 0",
                    null,
                    null,
                    null,
                    "$COL_CREATED_AT ASC"
                ).use { cursor ->
                    while (cursor.moveToNext()) add(cursorToAgent(cursor))
                }
            }
            threadsSnapshot = mutableListOf<ConversationThread>().apply {
                db.query(
                    TABLE_THREADS,
                    null,
                    null,
                    null,
                    null,
                    null,
                    "$COL_LAST_TIMESTAMP DESC"
                ).use { cursor ->
                    while (cursor.moveToNext()) {
                        val thread = cursorToThread(cursor)
                        if (thread.contactNotes.isNotBlank() ||
                            thread.isVip ||
                            thread.isBlocked ||
                            thread.replyMode != ContactReplyMode.DEFAULT ||
                            thread.preferredStyle != null ||
                            !thread.assignedAgentId.isNullOrBlank()
                        ) {
                            add(thread)
                        }
                    }
                }
            }
            macrosSnapshot = mutableListOf<VoiceMacro>().apply {
                db.query(TABLE_VOICE_MACROS, null, null, null, null, null, "$COL_TITLE ASC")
                    .use { cursor ->
                        while (cursor.moveToNext()) add(cursorToVoiceMacro(cursor))
                    }
            }
        }

        val root = JSONObject().apply {
            put("backupVersion", 2)
            put("exportedAtMs", System.currentTimeMillis())
            put("preferences", JSONObject().apply {
                put("userDisplayName", settings.userDisplayName)
                put("defaultStyle", settings.defaultStyle.name)
                put("replyLength", settings.replyLength.name)
                put("emojiLevel", settings.emojiLevel.name)
                put("replyLanguageMode", settings.replyLanguageMode.name)
                put("vipOnlyMode", settings.vipOnlyMode)
                put("otpShieldEnabled", settings.otpShieldEnabled)
                put("batchDelaySeconds", settings.batchDelaySeconds)
            })
            put("customAgents", JSONArray().apply {
                for (agent in agentsSnapshot) {
                    put(JSONObject().apply {
                        put("id", agent.id)
                        put("name", agent.name)
                        put("emoji", agent.emoji)
                        put("roleSummary", agent.roleSummary)
                        put("systemPrompt", agent.systemPrompt)
                        put("replyStyle", agent.replyStyle.name)
                        put("customStyleNote", agent.customStyleNote)
                        put("autoSend", agent.autoSend)
                        put("enabled", agent.enabled)
                        put("targetPackagesCsv", agent.targetPackagesCsv)
                        put("contactFilterCsv", agent.contactFilterCsv)
                        put("triggerKeywordsCsv", agent.triggerKeywordsCsv)
                        put("createdAt", agent.createdAt)
                    })
                }
            })
            put("threadMeta", JSONArray().apply {
                for (thread in threadsSnapshot) {
                    put(JSONObject().apply {
                        put("id", thread.id)
                        put("packageName", thread.packageName)
                        put("appName", thread.appName)
                        put("contactName", thread.contactName)
                        put("isGroup", thread.isGroup)
                        put("contactNotes", thread.contactNotes)
                        put("isVip", thread.isVip)
                        put("isBlocked", thread.isBlocked)
                        put("replyMode", thread.replyMode.name)
                        put("preferredStyle", thread.preferredStyle?.name ?: JSONObject.NULL)
                        put("assignedAgentId", thread.assignedAgentId ?: JSONObject.NULL)
                    })
                }
            })
            put("voiceMacros", JSONArray().apply {
                for (macro in macrosSnapshot) {
                    put(JSONObject().apply {
                        put("id", macro.id)
                        put("triggerPhrase", macro.triggerPhrase)
                        put("title", macro.title)
                        put("actionsCsv", macro.actionsCsv)
                    })
                }
            })
        }
        return root.toString(2)
    }

    fun importBackupJson(
        jsonText: String,
        settingsStore: SettingsStore? = null
    ): Result<Int> {
        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Backup JSON is empty"))
        }
        return try {
            val root = JSONObject(trimmed)
            var restoredCount = 0
            synchronized(dbLock) {
                val db = dbHelper.writableDatabase
                db.beginTransaction()
                try {
                    val prefsObj = root.optJSONObject("preferences")
                    if (prefsObj != null && settingsStore != null) {
                        settingsStore.updateSettings { current ->
                            current.copy(
                                userDisplayName = prefsObj.optString(
                                    "userDisplayName",
                                    current.userDisplayName
                                ).ifBlank { current.userDisplayName },
                                defaultStyle = ReplyStyle.fromName(
                                    prefsObj.optString("defaultStyle", current.defaultStyle.name),
                                    current.defaultStyle
                                ),
                                replyLength = ReplyLength.fromName(
                                    prefsObj.optString("replyLength", current.replyLength.name),
                                    current.replyLength
                                ),
                                emojiLevel = EmojiLevel.fromName(
                                    prefsObj.optString("emojiLevel", current.emojiLevel.name),
                                    current.emojiLevel
                                ),
                                replyLanguageMode = ReplyLanguageMode.fromName(
                                    prefsObj.optString(
                                        "replyLanguageMode",
                                        current.replyLanguageMode.name
                                    ),
                                    current.replyLanguageMode
                                ),
                                vipOnlyMode = prefsObj.optBoolean("vipOnlyMode", current.vipOnlyMode),
                                otpShieldEnabled = prefsObj.optBoolean(
                                    "otpShieldEnabled",
                                    current.otpShieldEnabled
                                ),
                                batchDelaySeconds = prefsObj.optInt(
                                    "batchDelaySeconds",
                                    current.batchDelaySeconds
                                )
                            )
                        }
                        restoredCount++
                    }

                    val agentsArray = root.optJSONArray("customAgents")
                    if (agentsArray != null) {
                        for (i in 0 until agentsArray.length()) {
                            val obj = agentsArray.optJSONObject(i) ?: continue
                            val name = obj.optString("name", "").trim()
                            if (name.isEmpty()) continue
                            val agentId = obj.optString("id", "").trim()
                                .ifEmpty { "agent_import_${System.currentTimeMillis()}_$i" }
                            val agent = AiAgent(
                                id = agentId,
                                name = name,
                                emoji = obj.optString("emoji", "🤖").ifBlank { "🤖" },
                                roleSummary = obj.optString("roleSummary", ""),
                                systemPrompt = obj.optString("systemPrompt", ""),
                                replyStyle = ReplyStyle.fromName(obj.optString("replyStyle", "FRIEND")),
                                customStyleNote = obj.optString("customStyleNote", ""),
                                autoSend = obj.optBoolean("autoSend", false),
                                enabled = obj.optBoolean("enabled", true),
                                targetPackagesCsv = obj.optString("targetPackagesCsv", ""),
                                contactFilterCsv = obj.optString("contactFilterCsv", ""),
                                triggerKeywordsCsv = obj.optString("triggerKeywordsCsv", ""),
                                isBuiltIn = false,
                                createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                            )
                            val values = DatabaseHelper.agentToContentValues(agent)
                            val updated = db.update(TABLE_AGENTS, values, "$COL_ID = ?", arrayOf(agent.id))
                            if (updated == 0) {
                                db.insertOrThrow(TABLE_AGENTS, null, values)
                            }
                            restoredCount++
                        }
                    }

                    val threadsArray = root.optJSONArray("threadMeta")
                    if (threadsArray != null) {
                        for (i in 0 until threadsArray.length()) {
                            val obj = threadsArray.optJSONObject(i) ?: continue
                            val pkg = obj.optString("packageName", "").trim()
                            val contact = obj.optString("contactName", "").trim()
                            val threadId = obj.optString("id", "").trim().ifEmpty {
                                if (pkg.isNotEmpty() && contact.isNotEmpty()) {
                                    ConnectedAppsCatalog.makeThreadId(pkg, contact)
                                } else {
                                    ""
                                }
                            }
                            if (threadId.isEmpty()) continue

                            val notes = obj.optString("contactNotes", "").trim()
                            val isVip = obj.optBoolean("isVip", false)
                            val isBlocked = obj.optBoolean("isBlocked", false)
                            val replyMode = ContactReplyMode.fromName(
                                obj.optString("replyMode", ContactReplyMode.DEFAULT.name)
                            )
                            val prefStyleRaw = if (obj.isNull("preferredStyle")) {
                                null
                            } else {
                                obj.optString("preferredStyle", "").trim().ifEmpty { null }
                            }
                            val assignedAgent = if (obj.isNull("assignedAgentId")) {
                                null
                            } else {
                                obj.optString("assignedAgentId", "").trim().ifEmpty { null }
                            }

                            val existing = getThreadLocked(db, threadId)
                            if (existing != null) {
                                val updatedThread = existing.copy(
                                    contactNotes = notes,
                                    isVip = isVip,
                                    isBlocked = isBlocked,
                                    replyMode = replyMode,
                                    preferredStyle = prefStyleRaw?.let { ReplyStyle.fromName(it) }
                                        ?: existing.preferredStyle,
                                    assignedAgentId = assignedAgent ?: existing.assignedAgentId
                                )
                                db.update(
                                    TABLE_THREADS,
                                    threadToContentValues(updatedThread),
                                    "$COL_ID = ?",
                                    arrayOf(threadId)
                                )
                                restoredCount++
                            } else if (pkg.isNotEmpty() && contact.isNotEmpty()) {
                                val appName = obj.optString("appName", "")
                                    .ifBlank { ConnectedAppsCatalog.displayNameForPackage(pkg) }
                                val newThread = ConversationThread(
                                    id = threadId,
                                    packageName = pkg,
                                    appName = appName,
                                    contactName = contact,
                                    isGroup = obj.optBoolean("isGroup", false),
                                    lastMessagePreview = "",
                                    lastTimestamp = System.currentTimeMillis(),
                                    unreadCount = 0,
                                    preferredStyle = prefStyleRaw?.let { ReplyStyle.fromName(it) },
                                    assignedAgentId = assignedAgent,
                                    contactNotes = notes,
                                    isVip = isVip,
                                    isBlocked = isBlocked,
                                    replyMode = replyMode
                                )
                                db.insertOrThrow(TABLE_THREADS, null, threadToContentValues(newThread))
                                restoredCount++
                            }
                        }
                    }

                    val macrosArray = root.optJSONArray("voiceMacros")
                    if (macrosArray != null) {
                        for (i in 0 until macrosArray.length()) {
                            val obj = macrosArray.optJSONObject(i) ?: continue
                            val trigger = obj.optString("triggerPhrase", "").trim()
                            if (trigger.isEmpty()) continue
                            val macroId = obj.optString("id", "").trim()
                                .ifEmpty { "macro_import_${System.currentTimeMillis()}_$i" }
                            val macro = VoiceMacro(
                                id = macroId,
                                triggerPhrase = trigger,
                                title = obj.optString("title", trigger).ifBlank { trigger },
                                actionsCsv = obj.optString("actionsCsv", "CATCH_UP")
                            )
                            val values = DatabaseHelper.voiceMacroToContentValues(macro)
                            val updated = db.update(
                                TABLE_VOICE_MACROS,
                                values,
                                "$COL_ID = ?",
                                arrayOf(macro.id)
                            )
                            if (updated == 0) {
                                db.insertOrThrow(TABLE_VOICE_MACROS, null, values)
                            }
                            restoredCount++
                        }
                    }

                    db.setTransactionSuccessful()
                } finally {
                    db.endTransaction()
                }
            }
            if (restoredCount > 0) bumpVersion()
            Result.success(restoredCount)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Populates realistic sample conversations and one pending draft when the database has no threads yet.
     */
    fun seedDemoConversationIfEmpty() {
        val seeded = synchronized(dbLock) {
            val db = dbHelper.writableDatabase
            if (queryCount(db, "SELECT COUNT(*) FROM $TABLE_THREADS") > 0) {
                return@synchronized false
            }

            val now = System.currentTimeMillis()
            val minute = 60_000L

            val mayaThreadId = ConnectedAppsCatalog.makeThreadId("com.whatsapp", "Maya Lin")
            val alexThreadId = ConnectedAppsCatalog.makeThreadId("org.telegram.messenger", "Alex Rivera")
            val jordanThreadId = ConnectedAppsCatalog.makeThreadId(
                "com.google.android.apps.messaging",
                "Jordan (Work)"
            )

            db.beginTransaction()
            try {
                // 1. Maya Lin (WhatsApp)
                upsertThreadLocked(
                    db,
                    ConversationThread(
                        id = mayaThreadId,
                        packageName = "com.whatsapp",
                        appName = "WhatsApp",
                        contactName = "Maya Lin",
                        isGroup = false,
                        lastMessagePreview = "10:30 works great! Did you finish the weekend playlist?",
                        lastTimestamp = now - 5 * minute,
                        unreadCount = 1,
                        preferredStyle = ReplyStyle.FRIEND,
                        assignedAgentId = "agent_buddy"
                    )
                )
                db.insertOrThrow(
                    TABLE_MESSAGES,
                    null,
                    messageToContentValues(
                        ChatMessage(
                            threadId = mayaThreadId,
                            senderName = "Maya Lin",
                            isIncoming = true,
                            text = "Hey! Are we still on for coffee and a walk tomorrow morning?",
                            timestamp = now - 45 * minute
                        )
                    )
                )
                db.insertOrThrow(
                    TABLE_MESSAGES,
                    null,
                    messageToContentValues(
                        ChatMessage(
                            threadId = mayaThreadId,
                            senderName = "Buddy",
                            isIncoming = false,
                            isAiGenerated = true,
                            agentId = "agent_buddy",
                            agentName = "Buddy",
                            text = "Yes definitely! How does 10:30 AM at the corner cafe sound?",
                            timestamp = now - 38 * minute,
                            deliveryStatus = "SENT"
                        )
                    )
                )
                db.insertOrThrow(
                    TABLE_MESSAGES,
                    null,
                    messageToContentValues(
                        ChatMessage(
                            threadId = mayaThreadId,
                            senderName = "Maya Lin",
                            isIncoming = true,
                            text = "10:30 works great! Did you finish the weekend playlist?",
                            timestamp = now - 5 * minute
                        )
                    )
                )

                // 2. Alex Rivera (Telegram) + PendingDraft
                val alexLatest = "No spoilers yet, game night at 9 or late coffee?"
                upsertThreadLocked(
                    db,
                    ConversationThread(
                        id = alexThreadId,
                        packageName = "org.telegram.messenger",
                        appName = "Telegram",
                        contactName = "Alex Rivera",
                        isGroup = false,
                        lastMessagePreview = alexLatest,
                        lastTimestamp = now - 2 * minute,
                        unreadCount = 1,
                        preferredStyle = ReplyStyle.WITTY,
                        assignedAgentId = "agent_witty"
                    )
                )
                db.insertOrThrow(
                    TABLE_MESSAGES,
                    null,
                    messageToContentValues(
                        ChatMessage(
                            threadId = alexThreadId,
                            senderName = "Alex Rivera",
                            isIncoming = true,
                            text = "Finally watched that sci-fi movie you recommended, my brain is melted!",
                            timestamp = now - 90 * minute
                        )
                    )
                )
                db.insertOrThrow(
                    TABLE_MESSAGES,
                    null,
                    messageToContentValues(
                        ChatMessage(
                            threadId = alexThreadId,
                            senderName = "You",
                            isIncoming = false,
                            text = "Told you! Wait until we break down that last twist.",
                            timestamp = now - 75 * minute,
                            deliveryStatus = "SENT"
                        )
                    )
                )
                db.insertOrThrow(
                    TABLE_MESSAGES,
                    null,
                    messageToContentValues(
                        ChatMessage(
                            threadId = alexThreadId,
                            senderName = "Alex Rivera",
                            isIncoming = true,
                            text = alexLatest,
                            timestamp = now - 2 * minute
                        )
                    )
                )
                db.insertOrThrow(
                    TABLE_PENDING_DRAFTS,
                    null,
                    draftToContentValues(
                        PendingDraft(
                            threadId = alexThreadId,
                            packageName = "org.telegram.messenger",
                            appName = "Telegram",
                            contactName = "Alex Rivera",
                            incomingMessage = alexLatest,
                            agentId = "agent_witty",
                            agentName = "Banter Pal",
                            primaryDraft = "My lips are sealed! Let's do game night at 9 and debrief between rounds.",
                            altFriendDraft = "Zero spoilers from me! Game night at 9 sounds awesome, let's do it!",
                            altChillDraft = "No spoilers haha, down for game night at 9 if you are.",
                            altPoliteDraft = "No spoilers at all! Game night at 9 works great for me.",
                            createdAt = now - 2 * minute,
                            status = STATUS_PENDING
                        )
                    )
                )

                // 3. Jordan (Work) (Google Messages)
                upsertThreadLocked(
                    db,
                    ConversationThread(
                        id = jordanThreadId,
                        packageName = "com.google.android.apps.messaging",
                        appName = "Google Messages",
                        contactName = "Jordan (Work)",
                        isGroup = false,
                        lastMessagePreview = "Hi Jordan, wrapping up the timeline notes and will send them this evening.",
                        lastTimestamp = now - 150 * minute,
                        unreadCount = 0,
                        preferredStyle = ReplyStyle.POLITE,
                        assignedAgentId = "agent_work"
                    )
                )
                db.insertOrThrow(
                    TABLE_MESSAGES,
                    null,
                    messageToContentValues(
                        ChatMessage(
                            threadId = jordanThreadId,
                            senderName = "Jordan (Work)",
                            isIncoming = true,
                            text = "Hi! Could you send the updated launch timeline before Monday's morning sync?",
                            timestamp = now - 180 * minute
                        )
                    )
                )
                db.insertOrThrow(
                    TABLE_MESSAGES,
                    null,
                    messageToContentValues(
                        ChatMessage(
                            threadId = jordanThreadId,
                            senderName = "Work Shield",
                            isIncoming = false,
                            isAiGenerated = true,
                            agentId = "agent_work",
                            agentName = "Work Shield",
                            text = "Hi Jordan, wrapping up the timeline notes and will send them this evening.",
                            timestamp = now - 150 * minute,
                            deliveryStatus = "SENT"
                        )
                    )
                )

                db.setTransactionSuccessful()
                true
            } finally {
                db.endTransaction()
            }
        }
        if (seeded) bumpVersion()
    }

    private fun bumpVersion() {
        dataVersion.update { it + 1L }
    }

    private fun getThreadLocked(db: SQLiteDatabase, threadId: String): ConversationThread? {
        db.query(
            TABLE_THREADS,
            null,
            "$COL_ID = ?",
            arrayOf(threadId),
            null,
            null,
            null,
            "1"
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursorToThread(cursor) else null
        }
    }

    private fun getAgentLocked(db: SQLiteDatabase, agentId: String): AiAgent? {
        db.query(
            TABLE_AGENTS,
            null,
            "$COL_ID = ?",
            arrayOf(agentId),
            null,
            null,
            null,
            "1"
        ).use { cursor ->
            return if (cursor.moveToFirst()) cursorToAgent(cursor) else null
        }
    }

    /**
     * Updates an existing thread in place or inserts a new one without triggering CASCADE delete.
     */
    private fun upsertThreadLocked(db: SQLiteDatabase, thread: ConversationThread) {
        val values = threadToContentValues(thread)
        val updated = db.update(TABLE_THREADS, values, "$COL_ID = ?", arrayOf(thread.id))
        if (updated == 0) {
            db.insertOrThrow(TABLE_THREADS, null, values)
        }
    }

    private fun queryCount(
        db: SQLiteDatabase,
        sql: String,
        selectionArgs: Array<String>? = null
    ): Int {
        db.rawQuery(sql, selectionArgs).use { cursor ->
            return if (cursor.moveToFirst()) cursor.getInt(0) else 0
        }
    }

    private fun threadToContentValues(thread: ConversationThread): ContentValues =
        ContentValues().apply {
            put(COL_ID, thread.id)
            put(COL_PACKAGE_NAME, thread.packageName)
            put(COL_APP_NAME, thread.appName)
            put(COL_CONTACT_NAME, thread.contactName)
            put(COL_IS_GROUP, if (thread.isGroup) 1 else 0)
            put(COL_LAST_MESSAGE_PREVIEW, thread.lastMessagePreview)
            put(COL_LAST_TIMESTAMP, thread.lastTimestamp)
            put(COL_UNREAD_COUNT, thread.unreadCount)
            if (thread.preferredStyle != null) {
                put(COL_PREFERRED_STYLE, thread.preferredStyle.name)
            } else {
                putNull(COL_PREFERRED_STYLE)
            }
            if (!thread.assignedAgentId.isNullOrBlank()) {
                put(COL_ASSIGNED_AGENT_ID, thread.assignedAgentId)
            } else {
                putNull(COL_ASSIGNED_AGENT_ID)
            }
            put(COL_CONTACT_NOTES, thread.contactNotes)
            put(COL_IS_VIP, if (thread.isVip) 1 else 0)
            put(COL_IS_BLOCKED, if (thread.isBlocked) 1 else 0)
            put(COL_REPLY_MODE, thread.replyMode.name)
        }

    private fun followUpToContentValues(reminder: FollowUpReminder): ContentValues =
        ContentValues().apply {
            put(COL_THREAD_ID, reminder.threadId)
            put(COL_CONTACT_NAME, reminder.contactName)
            put(COL_APP_NAME, reminder.appName)
            put(COL_SUMMARY, reminder.summary)
            put(COL_SOURCE_TEXT, reminder.sourceText)
            put(COL_COMPLETED, if (reminder.completed) 1 else 0)
            put(COL_CREATED_AT, reminder.createdAt)
        }

    private fun messageToContentValues(message: ChatMessage): ContentValues =
        ContentValues().apply {
            put(COL_THREAD_ID, message.threadId)
            put(COL_SENDER_NAME, message.senderName)
            put(COL_IS_INCOMING, if (message.isIncoming) 1 else 0)
            put(COL_IS_AI_GENERATED, if (message.isAiGenerated) 1 else 0)
            if (message.agentId != null) put(COL_AGENT_ID, message.agentId) else putNull(COL_AGENT_ID)
            if (message.agentName != null) put(COL_AGENT_NAME, message.agentName) else putNull(COL_AGENT_NAME)
            put(COL_TEXT, message.text)
            put(COL_TIMESTAMP, message.timestamp)
            put(COL_DELIVERY_STATUS, message.deliveryStatus)
        }

    private fun draftToContentValues(draft: PendingDraft): ContentValues =
        ContentValues().apply {
            put(COL_THREAD_ID, draft.threadId)
            put(COL_PACKAGE_NAME, draft.packageName)
            put(COL_APP_NAME, draft.appName)
            put(COL_CONTACT_NAME, draft.contactName)
            put(COL_INCOMING_MESSAGE, draft.incomingMessage)
            put(COL_AGENT_ID, draft.agentId)
            put(COL_AGENT_NAME, draft.agentName)
            put(COL_PRIMARY_DRAFT, draft.primaryDraft)
            put(COL_ALT_FRIEND_DRAFT, draft.altFriendDraft)
            put(COL_ALT_CHILL_DRAFT, draft.altChillDraft)
            put(COL_ALT_POLITE_DRAFT, draft.altPoliteDraft)
            put(COL_CREATED_AT, draft.createdAt)
            put(COL_STATUS, draft.status)
        }

    private fun friendChatToContentValues(entry: FriendChatEntry): ContentValues =
        ContentValues().apply {
            put(COL_SESSION_KEY, entry.sessionKey)
            put(COL_AGENT_ID, entry.agentId)
            put(COL_AGENT_NAME, entry.agentName)
            put(COL_IS_USER, if (entry.isUser) 1 else 0)
            put(COL_TEXT, entry.text)
            if (entry.referencedThreadId != null) {
                put(COL_REFERENCED_THREAD_ID, entry.referencedThreadId)
            } else {
                putNull(COL_REFERENCED_THREAD_ID)
            }
            put(COL_TIMESTAMP, entry.timestamp)
        }

    private fun cursorToThread(cursor: Cursor): ConversationThread {
        val styleRaw = cursor.optString(COL_PREFERRED_STYLE)
        return ConversationThread(
            id = cursor.reqString(COL_ID),
            packageName = cursor.reqString(COL_PACKAGE_NAME),
            appName = cursor.reqString(COL_APP_NAME),
            contactName = cursor.reqString(COL_CONTACT_NAME),
            isGroup = cursor.reqBool(COL_IS_GROUP),
            lastMessagePreview = cursor.reqString(COL_LAST_MESSAGE_PREVIEW),
            lastTimestamp = cursor.reqLong(COL_LAST_TIMESTAMP),
            unreadCount = cursor.reqInt(COL_UNREAD_COUNT),
            preferredStyle = styleRaw?.let { ReplyStyle.fromName(it) },
            assignedAgentId = cursor.optString(COL_ASSIGNED_AGENT_ID),
            contactNotes = cursor.reqString(COL_CONTACT_NOTES),
            isVip = cursor.reqBool(COL_IS_VIP),
            isBlocked = cursor.reqBool(COL_IS_BLOCKED),
            replyMode = ContactReplyMode.fromName(cursor.optString(COL_REPLY_MODE))
        )
    }

    private fun cursorToFollowUp(cursor: Cursor): FollowUpReminder = FollowUpReminder(
        id = cursor.reqLong(COL_ID),
        threadId = cursor.reqString(COL_THREAD_ID),
        contactName = cursor.reqString(COL_CONTACT_NAME),
        appName = cursor.reqString(COL_APP_NAME),
        summary = cursor.reqString(COL_SUMMARY),
        sourceText = cursor.reqString(COL_SOURCE_TEXT),
        completed = cursor.reqBool(COL_COMPLETED),
        createdAt = cursor.reqLong(COL_CREATED_AT)
    )

    private fun cursorToVoiceMacro(cursor: Cursor): VoiceMacro = VoiceMacro(
        id = cursor.reqString(COL_ID),
        triggerPhrase = cursor.reqString(COL_TRIGGER_PHRASE),
        title = cursor.reqString(COL_TITLE),
        actionsCsv = cursor.reqString(COL_ACTIONS_CSV)
    )

    private fun cursorToMessage(cursor: Cursor): ChatMessage = ChatMessage(
        id = cursor.reqLong(COL_ID),
        threadId = cursor.reqString(COL_THREAD_ID),
        senderName = cursor.reqString(COL_SENDER_NAME),
        isIncoming = cursor.reqBool(COL_IS_INCOMING),
        isAiGenerated = cursor.reqBool(COL_IS_AI_GENERATED),
        agentId = cursor.optString(COL_AGENT_ID),
        agentName = cursor.optString(COL_AGENT_NAME),
        text = cursor.reqString(COL_TEXT),
        timestamp = cursor.reqLong(COL_TIMESTAMP),
        deliveryStatus = cursor.reqString(COL_DELIVERY_STATUS, "RECEIVED")
    )

    private fun cursorToAgent(cursor: Cursor): AiAgent = AiAgent(
        id = cursor.reqString(COL_ID),
        name = cursor.reqString(COL_NAME),
        emoji = cursor.reqString(COL_EMOJI, "🤖"),
        roleSummary = cursor.reqString(COL_ROLE_SUMMARY),
        systemPrompt = cursor.reqString(COL_SYSTEM_PROMPT),
        replyStyle = ReplyStyle.fromName(cursor.optString(COL_REPLY_STYLE)),
        customStyleNote = cursor.reqString(COL_CUSTOM_STYLE_NOTE),
        autoSend = cursor.reqBool(COL_AUTO_SEND),
        enabled = cursor.reqBool(COL_ENABLED),
        targetPackagesCsv = cursor.reqString(COL_TARGET_PACKAGES_CSV),
        contactFilterCsv = cursor.reqString(COL_CONTACT_FILTER_CSV),
        triggerKeywordsCsv = cursor.reqString(COL_TRIGGER_KEYWORDS_CSV),
        isBuiltIn = cursor.reqBool(COL_IS_BUILT_IN),
        createdAt = cursor.reqLong(COL_CREATED_AT)
    )

    private fun cursorToDraft(cursor: Cursor): PendingDraft = PendingDraft(
        id = cursor.reqLong(COL_ID),
        threadId = cursor.reqString(COL_THREAD_ID),
        packageName = cursor.reqString(COL_PACKAGE_NAME),
        appName = cursor.reqString(COL_APP_NAME),
        contactName = cursor.reqString(COL_CONTACT_NAME),
        incomingMessage = cursor.reqString(COL_INCOMING_MESSAGE),
        agentId = cursor.reqString(COL_AGENT_ID),
        agentName = cursor.reqString(COL_AGENT_NAME),
        primaryDraft = cursor.reqString(COL_PRIMARY_DRAFT),
        altFriendDraft = cursor.reqString(COL_ALT_FRIEND_DRAFT),
        altChillDraft = cursor.reqString(COL_ALT_CHILL_DRAFT),
        altPoliteDraft = cursor.reqString(COL_ALT_POLITE_DRAFT),
        createdAt = cursor.reqLong(COL_CREATED_AT),
        status = cursor.reqString(COL_STATUS, STATUS_PENDING)
    )

    private fun cursorToFriendChatEntry(cursor: Cursor): FriendChatEntry = FriendChatEntry(
        id = cursor.reqLong(COL_ID),
        sessionKey = cursor.reqString(COL_SESSION_KEY),
        agentId = cursor.reqString(COL_AGENT_ID),
        agentName = cursor.reqString(COL_AGENT_NAME),
        isUser = cursor.reqBool(COL_IS_USER),
        text = cursor.reqString(COL_TEXT),
        referencedThreadId = cursor.optString(COL_REFERENCED_THREAD_ID),
        timestamp = cursor.reqLong(COL_TIMESTAMP)
    )

    private fun cursorToConnectedApp(cursor: Cursor): ConnectedApp = ConnectedApp(
        packageName = cursor.reqString(COL_PACKAGE_NAME),
        displayName = cursor.reqString(COL_DISPLAY_NAME),
        category = cursor.reqString(COL_CATEGORY),
        enabled = cursor.reqBool(COL_ENABLED),
        isCustom = cursor.reqBool(COL_IS_CUSTOM)
    )

    private fun Cursor.optString(column: String): String? {
        val idx = getColumnIndexOrThrow(column)
        return if (isNull(idx)) null else getString(idx)
    }

    private fun Cursor.reqString(column: String, default: String = ""): String =
        optString(column) ?: default

    private fun Cursor.reqLong(column: String, default: Long = 0L): Long {
        val idx = getColumnIndexOrThrow(column)
        return if (isNull(idx)) default else getLong(idx)
    }

    private fun Cursor.reqInt(column: String, default: Int = 0): Int {
        val idx = getColumnIndexOrThrow(column)
        return if (isNull(idx)) default else getInt(idx)
    }

    private fun Cursor.reqBool(column: String): Boolean = reqInt(column, 0) != 0

    companion object {
        private const val STATUS_PENDING = "PENDING"
    }
}
