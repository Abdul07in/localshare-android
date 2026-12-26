package com.example.utils

import android.content.Intent
import android.net.Uri
import android.os.Build
import com.example.server.NoteStore

sealed class SharedPayload {
    data class Files(val uris: List<Uri>) : SharedPayload()
    data class Text(val text: String) : SharedPayload()
    data class Mixed(val text: String, val uris: List<Uri>) : SharedPayload()
}

/**
 * Safely parses incoming Android Share Sheet intents (ACTION_SEND / ACTION_SEND_MULTIPLE).
 * Accepts strictly content:// URIs to avoid untrusted file:// path exposure.
 */
object ShareIntentHelper {
    private const val MAX_SHARED_FILES = 50

    fun fromIntent(intent: Intent?): SharedPayload? {
        if (intent == null) return null
        val action = intent.action ?: return null
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return null

        val uriSet = LinkedHashSet<Uri>()

        if (action == Intent.ACTION_SEND) {
            extractSingleStreamUri(intent)?.takeIf { it.isAllowedShareUri() }?.let(uriSet::add)
        } else {
            extractMultipleStreamUris(intent)
                .filter { it.isAllowedShareUri() }
                .take(MAX_SHARED_FILES)
                .forEach(uriSet::add)
        }

        // Also inspect ClipData for providers that attach URIs there instead of EXTRA_STREAM
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) {
                if (uriSet.size >= MAX_SHARED_FILES) break
                val itemUri = clip.getItemAt(i).uri
                if (itemUri != null && itemUri.isAllowedShareUri()) {
                    uriSet.add(itemUri)
                }
            }
        }

        val rawText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        val sanitizedText = NoteStore.sanitizeText(rawText)

        return when {
            uriSet.isNotEmpty() && sanitizedText.isNotEmpty() ->
                SharedPayload.Mixed(text = sanitizedText, uris = uriSet.toList())
            uriSet.isNotEmpty() ->
                SharedPayload.Files(uris = uriSet.toList())
            sanitizedText.isNotEmpty() ->
                SharedPayload.Text(text = sanitizedText)
            else -> null
        }
    }

    private fun Uri.isAllowedShareUri(): Boolean {
        return scheme.equals("content", ignoreCase = true)
    }

    @Suppress("DEPRECATION")
    private fun extractSingleStreamUri(intent: Intent): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }
    }

    @Suppress("DEPRECATION")
    private fun extractMultipleStreamUris(intent: Intent): List<Uri> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
        } else {
            intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM).orEmpty()
        }
    }
}
