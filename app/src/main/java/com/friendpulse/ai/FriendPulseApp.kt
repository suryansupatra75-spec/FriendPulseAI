package com.friendpulse.ai

import android.app.Application

/**
 * Application class initializing the shared [AppContainer] at process startup.
 */
class FriendPulseApp : Application() {

    lateinit var container: AppContainer

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}
