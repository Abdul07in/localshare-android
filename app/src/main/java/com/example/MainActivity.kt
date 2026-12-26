package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.LocalShareApp
import com.example.ui.MainViewModel
import com.example.utils.ShareIntentHelper
import com.example.utils.SharedPayload
import com.example.utils.ShortcutAction
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels {
        MainViewModel.Factory((application as LocalShareApplication).container.controller)
    }

    private val pendingShortcut = MutableStateFlow<ShortcutAction?>(null)
    private val pendingSharePayload = MutableStateFlow<SharedPayload?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            pendingShortcut.value = ShortcutAction.fromIntent(intent)
            pendingSharePayload.value = ShareIntentHelper.fromIntent(intent)
        }
        enableEdgeToEdge()
        setContent {
            val shortcut = pendingShortcut.collectAsStateWithLifecycle().value
            val sharePayload = pendingSharePayload.collectAsStateWithLifecycle().value
            LocalShareApp(
                viewModel = viewModel,
                pendingShortcut = shortcut,
                onShortcutHandled = { pendingShortcut.value = null },
                pendingSharePayload = sharePayload,
                onSharePayloadHandled = { pendingSharePayload.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        ShortcutAction.fromIntent(intent)?.let { pendingShortcut.value = it }
        ShareIntentHelper.fromIntent(intent)?.let { pendingSharePayload.value = it }
    }
}
