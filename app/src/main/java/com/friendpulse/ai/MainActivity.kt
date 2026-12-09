package com.friendpulse.ai

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModelProvider
import com.friendpulse.ai.service.FloatingFriendService
import com.friendpulse.ai.ui.FriendPulseRoot
import com.friendpulse.ai.ui.MainViewModel
import com.friendpulse.ai.ui.theme.FriendPulseTheme

/**
 * Main launcher activity hosting the Jetpack Compose root UI and live-call deep links.
 */
class MainActivity : ComponentActivity() {

    private lateinit var mainViewModel: MainViewModel

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && ::mainViewModel.isInitialized) {
            mainViewModel.startLiveCall()
        } else if (::mainViewModel.isInitialized) {
            mainViewModel.startLiveCall()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        mainViewModel = ViewModelProvider(
            this,
            ViewModelProvider.AndroidViewModelFactory.getInstance(application)
        )[MainViewModel::class.java]

        setContent {
            FriendPulseTheme {
                FriendPulseRoot(viewModel = mainViewModel)
            }
        }
        handleCallDeepLink(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleCallDeepLink(intent)
    }

    private fun handleCallDeepLink(incomingIntent: Intent?) {
        val shouldStartCall = incomingIntent?.getBooleanExtra(
            FloatingFriendService.EXTRA_START_LIVE_CALL,
            false
        ) == true
        if (!shouldStartCall) return

        incomingIntent?.removeExtra(FloatingFriendService.EXTRA_START_LIVE_CALL)
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            mainViewModel.startLiveCall()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }
}
