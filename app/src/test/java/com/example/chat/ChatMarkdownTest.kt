package com.example.chat

import com.example.ui.chat.ChatMarkdownParser
import com.example.ui.chat.MarkdownSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatMarkdownTest {

    @Test
    fun `parses bold, italic, strike, inline code, fenced code blocks, and safe links`() {
        val input = "Hello **world** *italic* _sub_ ~~old~~ `x=1` and https://example.com/a, plus:\n```kotlin\nval a = 2\n```"
        val segments = ChatMarkdownParser.parseSegments(input)

        assertTrue(segments.any { it == MarkdownSegment.Bold("world") })
        assertTrue(segments.any { it == MarkdownSegment.Italic("italic") })
        assertTrue(segments.any { it == MarkdownSegment.Italic("sub") })
        assertTrue(segments.any { it == MarkdownSegment.Strike("old") })
        assertTrue(segments.any { it == MarkdownSegment.InlineCode("x=1") })
        assertTrue(segments.any { it == MarkdownSegment.Link("https://example.com/a") })
        assertTrue(segments.any { it == MarkdownSegment.CodeBlock("val a = 2") })
        // Trailing comma separated cleanly from link
        assertTrue(segments.any { it == MarkdownSegment.Plain(",") })
    }

    @Test
    fun `does not split snake_case identifiers or accept javascript pseudo links`() {
        val segments = ChatMarkdownParser.parseSegments("check my_variable_name and javascript:alert(1)")
        assertEquals(
            listOf(MarkdownSegment.Plain("check my_variable_name and javascript:alert(1)")),
            segments,
        )
        assertFalse(segments.any { it is MarkdownSegment.Italic || it is MarkdownSegment.Link })
    }
}
