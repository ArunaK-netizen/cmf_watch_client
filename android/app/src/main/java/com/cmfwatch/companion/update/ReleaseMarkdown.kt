package com.cmfwatch.companion.update

/**
 * Lightweight, pure-Kotlin GitHub Release markdown parser used for the in-app update sheet.
 * Converts `#`/`##`/`###` headings, bullet/numbered lists, blockquotes, horizontal rules, and
 * inline `**bold**`, `*italic*`, `` `code` ``, and `[label](url)` spans without raw syntax leakage.
 */
object ReleaseMarkdown {

    sealed interface Block {
        data class Heading(val level: Int, val spans: List<Span>) : Block
        data class Bullet(val indent: Int, val spans: List<Span>) : Block
        data class Numbered(val number: String, val spans: List<Span>) : Block
        data class Quote(val spans: List<Span>) : Block
        data class Paragraph(val spans: List<Span>) : Block
        data object Divider : Block
    }

    sealed interface Span {
        data class Plain(val text: String) : Span
        data class Bold(val text: String) : Span
        data class Italic(val text: String) : Span
        data class Code(val text: String) : Span
        data class Link(val label: String, val url: String) : Span
    }

    private val headingRegex = Regex("""^(#{1,4})\s+(.+?)\s*#*\s*$""")
    private val bulletRegex = Regex("""^(\s*)[-*+]\s+(.+)$""")
    private val numberedRegex = Regex("""^\s*(\d+\.)\s+(.+)$""")
    private val dividerRegex = Regex("""^\s*([-*_])\1{2,}\s*$""")

    fun parseBlocks(markdown: String): List<Block> {
        if (markdown.isBlank()) return emptyList()
        val blocks = mutableListOf<Block>()
        val paragraphLines = mutableListOf<String>()

        fun flushParagraph() {
            if (paragraphLines.isNotEmpty()) {
                val joined = paragraphLines.joinToString(" ").trim()
                if (joined.isNotEmpty()) {
                    blocks += Block.Paragraph(parseInline(joined))
                }
                paragraphLines.clear()
            }
        }

        val normalized = markdown.replace("\r\n", "\n").replace('\r', '\n')
        for (rawLine in normalized.lines()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) {
                flushParagraph()
                continue
            }

            if (dividerRegex.matches(trimmed)) {
                flushParagraph()
                blocks += Block.Divider
                continue
            }

            headingRegex.matchEntire(trimmed)?.let { m ->
                flushParagraph()
                blocks += Block.Heading(
                    level = m.groupValues[1].length.coerceIn(1, 4),
                    spans = parseInline(m.groupValues[2].trim())
                )
                continue
            }

            bulletRegex.matchEntire(rawLine)?.let { m ->
                flushParagraph()
                val indent = (m.groupValues[1].length / 2).coerceIn(0, 2)
                blocks += Block.Bullet(indent = indent, spans = parseInline(m.groupValues[2].trim()))
                continue
            }

            numberedRegex.matchEntire(rawLine)?.let { m ->
                flushParagraph()
                blocks += Block.Numbered(number = m.groupValues[1], spans = parseInline(m.groupValues[2].trim()))
                continue
            }

            if (trimmed.startsWith(">")) {
                flushParagraph()
                val content = trimmed.removePrefix(">").trimStart()
                if (content.isNotEmpty()) {
                    blocks += Block.Quote(parseInline(content))
                }
                continue
            }

            paragraphLines += trimmed
        }
        flushParagraph()
        return blocks
    }

    fun parseInline(text: String): List<Span> {
        val spans = mutableListOf<Span>()
        val buf = StringBuilder()
        var i = 0

        fun flushPlain() {
            if (buf.isNotEmpty()) {
                spans += Span.Plain(buf.toString())
                buf.clear()
            }
        }

        while (i < text.length) {
            // Link: [label](url)
            if (text[i] == '[') {
                val closeBracket = text.indexOf(']', i + 1)
                if (closeBracket > i && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 1) {
                        val label = text.substring(i + 1, closeBracket)
                        val url = text.substring(closeBracket + 2, closeParen)
                        flushPlain()
                        spans += Span.Link(label, url)
                        i = closeParen + 1
                        continue
                    }
                }
            }

            // Inline code: `code`
            if (text[i] == '`') {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    flushPlain()
                    spans += Span.Code(text.substring(i + 1, end))
                    i = end + 1
                    continue
                }
            }

            // Bold: **text** or __text__
            if (i + 1 < text.length && ((text[i] == '*' && text[i + 1] == '*') || (text[i] == '_' && text[i + 1] == '_'))) {
                val marker = text.substring(i, i + 2)
                val end = text.indexOf(marker, i + 2)
                if (end > i + 2) {
                    flushPlain()
                    spans += Span.Bold(text.substring(i + 2, end))
                    i = end + 2
                    continue
                }
            }

            // Italic: *text* or _text_
            if (text[i] == '*' || (text[i] == '_' && (i == 0 || text[i - 1].isWhitespace()))) {
                val marker = text[i]
                val end = text.indexOf(marker, i + 1)
                if (end > i + 1 && !text.substring(i + 1, end).contains('\n')) {
                    flushPlain()
                    spans += Span.Italic(text.substring(i + 1, end))
                    i = end + 1
                    continue
                }
            }

            buf.append(text[i])
            i++
        }
        flushPlain()
        return spans
    }
}
