package com.example.storage

import com.example.domain.model.TextSender
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TextShareRepositoryTest {

    @Test
    fun `addText validates, trims, lists newest first, and deletes`() {
        val repo = TextShareRepository()
        assertNull(repo.addText("   ", TextSender.HOST))

        val first = repo.addText("Hello LAN", TextSender.HOST)
        assertNotNull(first)
        Thread.sleep(5)
        val second = repo.addText("From browser", TextSender.CLIENT)
        assertNotNull(second)

        assertEquals(2, repo.texts.value.size)
        assertEquals(second!!.id, repo.texts.value.first().id)

        assertTrue(repo.deleteText(first!!.id))
        assertEquals(1, repo.texts.value.size)
        assertFalse(repo.deleteText("missing"))
    }

    @Test
    fun `addText preserves multiline code, Bengali, emoji, URLs, and enforces limit`() {
        val repo = TextShareRepository()
        val richText = """
            |    fun greet() {
            |        println("হ্যালো বিশ্ব 🚀 https://example.com/a?b=1&c=2")
            |    }
        """.trimMargin()

        val saved = repo.addText(richText, TextSender.CLIENT, "Web Client")
        assertNotNull(saved)
        assertEquals(richText, saved!!.content)

        val atLimit = "অ".repeat(TextShareRepository.MAX_TEXT_LENGTH)
        assertNotNull(repo.addText(atLimit, TextSender.HOST))

        val overLimit = "অ".repeat(TextShareRepository.MAX_TEXT_LENGTH + 1)
        assertNull(repo.addText(overLimit, TextSender.HOST))
    }

    @Test
    fun `pinning promotes text to top and archiving clears pin cleanly`() {
        val repo = TextShareRepository()
        val older = repo.addText("Older snippet", TextSender.CLIENT)!!
        Thread.sleep(5)
        val newer = repo.addText("Newer snippet", TextSender.HOST)!!

        assertEquals(newer.id, repo.texts.value.first().id)

        val pinned = repo.togglePinText(older.id)!!
        assertTrue(pinned.isPinned)
        assertEquals(older.id, repo.texts.value.first().id)

        val archived = repo.toggleArchiveText(older.id)!!
        assertTrue(archived.isArchived)
        assertFalse(archived.isPinned)
        assertEquals(newer.id, repo.texts.value.first { !it.isArchived }.id)

        val restored = repo.toggleArchiveText(older.id)!!
        assertFalse(restored.isArchived)
    }
}
