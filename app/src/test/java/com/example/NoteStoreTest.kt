package com.example

import com.example.server.NoteStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteStoreTest {

    @Test
    fun addAndSanitizeNote() {
        val store = NoteStore()
        val note = store.addNote(
            rawText = "  Hello\u0000\r\nWorld  ",
            authorName = "Laptop\nBad",
            authorIp = "192.168.1.20",
        )
        assertNotNull(note)
        assertEquals("Hello\nWorld", note!!.text)
        assertEquals("LaptopBad", note.authorName)
        assertEquals(1, store.getSnapshot().size)
    }

    @Test
    fun blankNoteRejected() {
        val store = NoteStore()
        assertNull(store.addNote("   \n\r\t  ", "Host", "127.0.0.1"))
        assertEquals(0, store.getSnapshot().size)
    }

    @Test
    fun capsNoteCountAndLength() {
        val store = NoteStore()
        val huge = "a".repeat(NoteStore.MAX_NOTE_CHARS + 500)
        val trimmed = store.addNote(huge, "Host", "127.0.0.1")
        assertEquals(NoteStore.MAX_NOTE_CHARS, trimmed!!.text.length)

        repeat(NoteStore.MAX_NOTES + 10) { i ->
            store.addNote("note-$i", "Host", "127.0.0.1")
        }
        assertEquals(NoteStore.MAX_NOTES, store.getSnapshot().size)
        assertEquals("note-${NoteStore.MAX_NOTES + 9}", store.getSnapshot().first().text)
    }

    @Test
    fun deleteAndClearNotes() {
        val store = NoteStore()
        val n1 = store.addNote("first", "Host", "127.0.0.1")!!
        store.addNote("second", "Host", "127.0.0.1")
        assertTrue(store.deleteNote(n1.id))
        assertFalse(store.deleteNote("missing-id"))
        assertEquals(1, store.getSnapshot().size)

        store.clear()
        assertEquals(0, store.getSnapshot().size)
    }
}
