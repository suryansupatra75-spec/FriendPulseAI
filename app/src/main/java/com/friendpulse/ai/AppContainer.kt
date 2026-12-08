package com.friendpulse.ai

import android.content.Context
import com.friendpulse.ai.ai.AiProviderClient
import com.friendpulse.ai.data.ConversationRepository
import com.friendpulse.ai.data.DatabaseHelper
import com.friendpulse.ai.data.SettingsStore
import com.friendpulse.ai.service.AutoReplyOrchestrator
import com.friendpulse.ai.voice.VoiceFriendController

/**
 * Manual dependency container holding singleton database, settings, AI client, orchestrator,
 * and continuous voice controller.
 */
class AppContainer(context: Context) {

    private val appContext: Context = context.applicationContext ?: context

    val dbHelper: DatabaseHelper = DatabaseHelper(appContext)
    val repository: ConversationRepository = ConversationRepository(dbHelper)
    val settingsStore: SettingsStore = SettingsStore(appContext)
    val aiClient: AiProviderClient = AiProviderClient()
    val orchestrator: AutoReplyOrchestrator = AutoReplyOrchestrator(
        repository = repository,
        settingsStore = settingsStore,
        aiClient = aiClient
    )
    val voiceController: VoiceFriendController by lazy {
        VoiceFriendController(appContext, settingsStore)
    }
}
