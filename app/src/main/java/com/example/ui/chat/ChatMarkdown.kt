package com.example.ui.chat

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.MidnightElevatedSurface
import com.example.ui.theme.WarningAmber

sealed class MarkdownSegment {
    data class Plain(val text: String) : MarkdownSegment()
    data class Bold(val text: String) : MarkdownSegment()
    data class Italic(val text: String) : MarkdownSegment()
    data class Strike(val text: String) : MarkdownSegment()
    data class InlineCode(val text: String) : MarkdownSegment()
    data class CodeBlock(val text: String) : MarkdownSegment()
    data class Link(val url: String) : MarkdownSegment()
}

object ChatMarkdownParser {
    private val TOKEN_REGEX = Regex(
        pattern = """```(?:\w+\n)?([\s\S]*?)```|`([^`\n]+)`|\*\*([^*\n]+)\*\*|~~([^~\n]+)~~|(?<!\w)\*([^*\n]+)\*(?!\w)|(?<!\w)_([^_\n]+)_(?!\w)|(https?://[^\s<>"'`]+)""",
    )

    fun parseSegments(input: String): List<MarkdownSegment> {
        if (input.isEmpty()) return emptyList()
        val segments = ArrayList<MarkdownSegment>()
        var cursor = 0
        for (match in TOKEN_REGEX.findAll(input)) {
            if (match.range.first > cursor) {
                segments.add(MarkdownSegment.Plain(input.substring(cursor, match.range.first)))
            }
            val groups = match.groups
            when {
                groups[1] != null -> segments.add(MarkdownSegment.CodeBlock(groups[1]!!.value.trim('\n')))
                groups[2] != null -> segments.add(MarkdownSegment.InlineCode(groups[2]!!.value))
                groups[3] != null -> segments.add(MarkdownSegment.Bold(groups[3]!!.value))
                groups[4] != null -> segments.add(MarkdownSegment.Strike(groups[4]!!.value))
                groups[5] != null -> segments.add(MarkdownSegment.Italic(groups[5]!!.value))
                groups[6] != null -> segments.add(MarkdownSegment.Italic(groups[6]!!.value))
                groups[7] != null -> {
                    val rawUrl = groups[7]!!.value
                    val trimmed = rawUrl.trimEnd('.', ',', ';', ':', '!', '?', ')')
                    segments.add(MarkdownSegment.Link(trimmed))
                    val trailing = rawUrl.length - trimmed.length
                    if (trailing > 0) {
                        segments.add(MarkdownSegment.Plain(rawUrl.takeLast(trailing)))
                    }
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < input.length) {
            segments.add(MarkdownSegment.Plain(input.substring(cursor)))
        }
        return segments
    }

    fun buildAnnotatedString(
        input: String,
        linkColor: Color = ElectricBlue,
        codeBackground: Color = MidnightElevatedSurface,
        highlightQuery: String = "",
        highlightBackground: Color = WarningAmber.copy(alpha = 0.38f),
    ): AnnotatedString {
        val segments = parseSegments(input)
        val built = buildAnnotatedString {
            for (seg in segments) {
                when (seg) {
                    is MarkdownSegment.Plain -> append(seg.text)
                    is MarkdownSegment.Bold -> {
                        val start = length
                        append(seg.text)
                        addStyle(SpanStyle(fontWeight = FontWeight.Bold), start, length)
                    }
                    is MarkdownSegment.Italic -> {
                        val start = length
                        append(seg.text)
                        addStyle(SpanStyle(fontStyle = FontStyle.Italic), start, length)
                    }
                    is MarkdownSegment.Strike -> {
                        val start = length
                        append(seg.text)
                        addStyle(SpanStyle(textDecoration = TextDecoration.LineThrough), start, length)
                    }
                    is MarkdownSegment.InlineCode -> {
                        val start = length
                        append(" ${seg.text} ")
                        addStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = codeBackground,
                            ),
                            start,
                            length,
                        )
                    }
                    is MarkdownSegment.CodeBlock -> {
                        val start = length
                        append("\n${seg.text}\n")
                        addStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = codeBackground,
                            ),
                            start,
                            length,
                        )
                    }
                    is MarkdownSegment.Link -> {
                        val start = length
                        append(seg.url)
                        addLink(
                            url = LinkAnnotation.Url(
                                url = seg.url,
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = linkColor,
                                        textDecoration = TextDecoration.Underline,
                                    ),
                                ),
                            ),
                            start = start,
                            end = length,
                        )
                    }
                }
            }
        }

        val needle = highlightQuery.trim()
        if (needle.isEmpty()) return built
        val plain = built.text
        return buildAnnotatedString {
            append(built)
            var searchStart = 0
            while (searchStart < plain.length) {
                val found = plain.indexOf(needle, startIndex = searchStart, ignoreCase = true)
                if (found < 0) break
                addStyle(
                    SpanStyle(background = highlightBackground),
                    start = found,
                    end = found + needle.length,
                )
                searchStart = found + needle.length
            }
        }
    }
}
