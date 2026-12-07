package com.friendpulse.ai

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.ViewModelProvider
import com.friendpulse.ai.ui.FriendPulseRoot
import com.friendpulse.ai.ui.MainViewModel
import com.friendpulse.ai.ui.theme.FriendPulseTheme

/**
 * Main launcher activity hosting the Jetpack Compose root UI.
 */
class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val viewModel = ViewModelProvider(
            this,
            ViewModelProvider.AndroidViewModelFactory.getInstance(application)
        )[MainViewModel::class.java]

        setContent {
            FriendPulseTheme {
                FriendPulseRoot(viewModel = viewModel)
            }
        }
    }
}
