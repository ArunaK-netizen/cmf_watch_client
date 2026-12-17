package com.cmfwatch.companion.ui.coach

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cmfwatch.companion.ui.theme.CmfOnSurface
import com.cmfwatch.companion.ui.theme.CmfOnSurfaceVariant
import com.cmfwatch.companion.ui.theme.CmfOutlineVariant
import com.cmfwatch.companion.ui.theme.CmfPrimary
import com.cmfwatch.companion.ui.theme.CmfPrimaryContainer
import com.cmfwatch.companion.ui.theme.HeadlineFontFamily
import com.cmfwatch.companion.ui.theme.InterFontFamily
import com.cmfwatch.companion.ui.theme.LightCmfPalette

sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Bullet(val indent: Int, val text: String) : MarkdownBlock
    data class Numbered(val number: String, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data object Divider : MarkdownBlock
}

internal fun parseMarkdownBlocks(raw: String): List<MarkdownBlock> {
    if (raw.isBlank()) return emptyList()
    val blocks = mutableListOf<MarkdownBlock>()
    val paragraphLines = mutableListOf<String>()

    fun flushParagraph() {
        if (paragraphLines.isNotEmpty()) {
            blocks += MarkdownBlock.Paragraph(paragraphLines.joinToString("\n"))
            paragraphLines.clear()
        }
    }

    val numberedRegex = Regex("^\\s*(\\d+)[.)]\\s+(.*)$")
    val bulletRegex = Regex("^(\\s*)[-+*•]\\s+(.*)$")
    val headingRegex = Regex("^\\s*(#{1,4})\\s+(.*)$")
    val dividerRegex = Regex("^\\s*([-*_])\\1{2,}\\s*$")

    raw.lines().forEach { line ->
        val trimmed = line.trim()
        when {
            trimmed.isEmpty() -> flushParagraph()
            dividerRegex.matches(line) -> {
                flushParagraph()
                blocks += MarkdownBlock.Divider
            }
            headingRegex.find(line) != null -> {
                flushParagraph()
                val m = headingRegex.find(line)!!
                blocks += MarkdownBlock.Heading(
                    level = m.groupValues[1].length.coerceIn(1, 4),
                    text = m.groupValues[2].trim().trimEnd('#').trim()
                )
            }
            bulletRegex.find(line) != null -> {
                flushParagraph()
                val m = bulletRegex.find(line)!!
                blocks += MarkdownBlock.Bullet(
                    indent = (m.groupValues[1].length / 2).coerceAtMost(2),
                    text = m.groupValues[2].trim()
                )
            }
            numberedRegex.find(line) != null -> {
                flushParagraph()
                val m = numberedRegex.find(line)!!
                blocks += MarkdownBlock.Numbered(
                    number = m.groupValues[1],
                    text = m.groupValues[2].trim()
                )
            }
            else -> paragraphLines += trimmed
        }
    }
    flushParagraph()
    return blocks
}

internal fun parseMarkdownInline(
    text: String,
    accentColor: Color = LightCmfPalette.primary,
    codeBg: Color = LightCmfPalette.primaryContainer.copy(alpha = 0.12f),
    boldColor: Color = LightCmfPalette.onSurface
): AnnotatedString = buildAnnotatedString {
    var i = 0
    val n = text.length
    while (i < n) {
        when {
            // Bold+Italic ***...***
            text.startsWith("***", i) -> {
                val end = text.indexOf("***", i + 3)
                if (end > i + 3) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontStyle = FontStyle.Italic, color = boldColor)) {
                        append(parseMarkdownInline(text.substring(i + 3, end), accentColor, codeBg, boldColor))
                    }
                    i = end + 3
                } else {
                    append(text[i])
                    i++
                }
            }
            // Bold **...** or __...__
            (text.startsWith("**", i) || text.startsWith("__", i)) -> {
                val marker = text.substring(i, i + 2)
                val end = text.indexOf(marker, i + 2)
                if (end > i + 2) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = boldColor)) {
                        append(parseMarkdownInline(text.substring(i + 2, end), accentColor, codeBg, boldColor))
                    }
                    i = end + 2
                } else {
                    append(text[i])
                    i++
                }
            }
            // Inline code `...`
            text[i] == '`' -> {
                val end = text.indexOf('`', i + 1)
                if (end > i + 1) {
                    withStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Medium,
                            color = accentColor,
                            background = codeBg
                        )
                    ) {
                        append(" ${text.substring(i + 1, end)} ")
                    }
                    i = end + 1
                } else {
                    append(text[i])
                    i++
                }
            }
            // Italic *...* (not ** and not stray bullet)
            text[i] == '*' && (i + 1 < n && text[i + 1] != ' ') -> {
                val end = text.indexOf('*', i + 1)
                if (end > i + 1 && !text.substring(i + 1, end).contains('\n')) {
                    withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                        append(parseMarkdownInline(text.substring(i + 1, end), accentColor, codeBg, boldColor))
                    }
                    i = end + 1
                } else {
                    append(text[i])
                    i++
                }
            }
            // Markdown link [label](url)
            text[i] == '[' -> {
                val closeBracket = text.indexOf(']', i + 1)
                if (closeBracket > i + 1 && closeBracket + 1 < n && text[closeBracket + 1] == '(') {
                    val closeParen = text.indexOf(')', closeBracket + 2)
                    if (closeParen > closeBracket + 2) {
                        val label = text.substring(i + 1, closeBracket)
                        withStyle(
                            SpanStyle(
                                color = accentColor,
                                fontWeight = FontWeight.Medium,
                                textDecoration = TextDecoration.Underline
                            )
                        ) {
                            append(label)
                        }
                        i = closeParen + 1
                        continue
                    }
                }
                append(text[i])
                i++
            }
            else -> {
                append(text[i])
                i++
            }
        }
    }
}

@Composable
fun MarkdownMessageText(
    markdown: String,
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) { parseMarkdownBlocks(markdown) }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        blocks.forEachIndexed { idx, block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val accent = CmfPrimary
                    val codeBg = CmfPrimaryContainer.copy(alpha = 0.12f)
                    val boldColor = CmfOnSurface
                    if (idx > 0) Spacer(Modifier.height(2.dp))
                    val size = when (block.level) {
                        1 -> 18.sp
                        2 -> 16.sp
                        3 -> 15.sp
                        else -> 14.sp
                    }
                    Text(
                        text = remember(block.text, accent, codeBg, boldColor) {
                            parseMarkdownInline(block.text, accent, codeBg, boldColor)
                        },
                        fontFamily = HeadlineFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = size,
                        lineHeight = (size.value + 5).sp,
                        color = CmfOnSurface
                    )
                }
                is MarkdownBlock.Bullet -> {
                    val accent = CmfPrimary
                    val codeBg = CmfPrimaryContainer.copy(alpha = 0.12f)
                    val boldColor = CmfOnSurface
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = (block.indent * 12).dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "•",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = CmfPrimary
                        )
                        Text(
                            text = remember(block.text, accent, codeBg, boldColor) {
                                parseMarkdownInline(block.text, accent, codeBg, boldColor)
                            },
                            fontFamily = InterFontFamily,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = CmfOnSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                is MarkdownBlock.Numbered -> {
                    val accent = CmfPrimary
                    val codeBg = CmfPrimaryContainer.copy(alpha = 0.12f)
                    val boldColor = CmfOnSurface
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "${block.number}.",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = CmfPrimary
                        )
                        Text(
                            text = remember(block.text, accent, codeBg, boldColor) {
                                parseMarkdownInline(block.text, accent, codeBg, boldColor)
                            },
                            fontFamily = InterFontFamily,
                            fontSize = 14.sp,
                            lineHeight = 21.sp,
                            color = CmfOnSurface,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                is MarkdownBlock.Paragraph -> {
                    val accent = CmfPrimary
                    val codeBg = CmfPrimaryContainer.copy(alpha = 0.12f)
                    val boldColor = CmfOnSurface
                    // Render line-only **Bold Header** cleanly when a line is purely bold
                    val clean = remember(block.text, accent, codeBg, boldColor) {
                        parseMarkdownInline(block.text, accent, codeBg, boldColor)
                    }
                    Text(
                        text = clean,
                        fontFamily = InterFontFamily,
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        color = CmfOnSurface
                    )
                }
                MarkdownBlock.Divider -> {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .height(1.dp)
                            .background(CmfOutlineVariant.copy(alpha = 0.45f))
                    )
                }
            }
        }
    }
}
