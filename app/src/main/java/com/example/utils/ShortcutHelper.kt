package com.example.utils

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.MainActivity
import com.example.R

enum class ShortcutAction(val actionString: String) {
    START_SHARING("com.example.shortcut.START_SHARING"),
    STOP_SHARING("com.example.shortcut.STOP_SHARING"),
    OPEN_FILES("com.example.shortcut.OPEN_FILES"),
    OPEN_TRANSFERS("com.example.shortcut.OPEN_TRANSFERS"),
    OPEN_HOTSPOT("com.example.shortcut.OPEN_HOTSPOT");

    companion object {
        fun fromIntent(intent: Intent?): ShortcutAction? {
            val act = intent?.action ?: return null
            return entries.firstOrNull { it.actionString == act }
        }
    }
}

object ShortcutHelper {
    private const val DYNAMIC_TOGGLE_ID = "toggle_sharing_dynamic"

    /**
     * Updates the top-ranked dynamic launcher shortcut to match live server state
     * (Start Sharing when stopped, Stop Sharing when running).
     */
    fun syncDynamicShortcut(context: Context, isRunning: Boolean) {
        runCatching {
            val action = if (isRunning) ShortcutAction.STOP_SHARING else ShortcutAction.START_SHARING
            val intent = Intent(context, MainActivity::class.java).apply {
                this.action = action.actionString
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val shortcut = ShortcutInfoCompat.Builder(context, DYNAMIC_TOGGLE_ID)
                .setShortLabel(
                    context.getString(
                        if (isRunning) R.string.shortcut_stop_short else R.string.shortcut_start_short,
                    ),
                )
                .setLongLabel(
                    context.getString(
                        if (isRunning) R.string.shortcut_stop_long else R.string.shortcut_start_long,
                    ),
                )
                .setIcon(
                    IconCompat.createWithResource(
                        context,
                        if (isRunning) R.drawable.ic_shortcut_stop else R.drawable.ic_shortcut_start,
                    ),
                )
                .setRank(0)
                .setIntent(intent)
                .build()

            ShortcutManagerCompat.setDynamicShortcuts(context, listOf(shortcut))
        }
    }
}
