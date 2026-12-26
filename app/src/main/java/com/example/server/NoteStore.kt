package com.example.server

import com.example.data.model.SharedNote
import com.example.data.security.RateLimiter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Ephemeral, thread-safe in-memory store for instant text & clipboard snippets
 * exchanged between the host device and paired local browsers.
 */
class NoteStore {
    private val lock = Any()
    private val entries = ArrayDeque<SharedNote>()
    val rateLimiter = RateLimiter(maxRequests = 25, windowMillis = 60_000L)

    private val _notes = MutableStateFlow<List<SharedNote>>(emptyList())
    val notes: StateFlow<List<SharedNote>> = _notes.asStateFlow()

    fun addNote(
        rawText: String,
        authorName: String,
        authorIp: String,
    ): SharedNote? {
        val cleaned = sanitizeText(rawText)
        if (cleaned.isEmpty()) return null
        val safeAuthor = authorName
            .replace(Regex("[\\u0000-\\u001F\\u007F]"), "")
            .trim()
            .take(40)
            .ifEmpty { "Device" }

        val note = SharedNote(
            id = UUID.randomUUID().toString(),
            text = cleaned,
            authorName = safeAuthor,
            authorIp = authorIp.take(64),
            createdAt = System.currentTimeMillis(),
        )
        synchronized(lock) {
            entries.addFirst(note)
            while (entries.size > MAX_NOTES) {
                entries.removeLast()
            }
            _notes.value = entries.toList()
        }
        return note
    }

    fun deleteNote(id: String): Boolean {
        synchronized(lock) {
            val removed = entries.removeAll { it.id == id }
            if (removed) {
                _notes.value = entries.toList()
            }
            return removed
        }
    }

    fun clear() {
        synchronized(lock) {
            if (entries.isEmpty()) return
            entries.clear()
            _notes.value = emptyList()
        }
    }

    fun getSnapshot(): List<SharedNote> = synchronized(lock) { entries.toList() }

    companion object {
        const val MAX_NOTE_CHARS = 16_384
        const val MAX_NOTES = 50

        fun sanitizeText(raw: String): String {
            return raw
                .replace("\u0000", "")
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .trim()
                .take(MAX_NOTE_CHARS)
        }
    }
}
