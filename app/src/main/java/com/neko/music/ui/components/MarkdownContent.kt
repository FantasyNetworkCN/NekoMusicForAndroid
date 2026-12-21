package com.neko.music.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.neko.music.ui.theme.RoseRed

private sealed interface MarkdownBlock {
    data class Heading(val level: Int, val text: String) : MarkdownBlock
    data class Paragraph(val text: String) : MarkdownBlock
    data class BulletList(val items: List<String>) : MarkdownBlock
    data class OrderedList(val items: List<String>) : MarkdownBlock
    data class Quote(val text: String) : MarkdownBlock
    data class Table(val headers: List<String>, val rows: List<List<String>>) : MarkdownBlock
    data object Divider : MarkdownBlock
}

private val inlineTokenRegex = Regex(
    """(\*\*[^*\n]+\*\*|\[[^\]\n]+]\([^)\s]+\)|https?://[^\s<>()]+)"""
)
private val orderedItemRegex = Regex("""^\d+\.\s+""")
private val dividerRegex = Regex("""^---+$""")
private val tableSeparatorRegex = Regex("""^\|?\s*:?-{3,}:?\s*(\|\s*:?-{3,}:?\s*)*\|?$""")

/**
 * 法律文档 Markdown 展示（Android）。
 *
 * 支持后台实际使用的语法子集：标题、段落、加粗、链接、引用、列表、分隔线与表格；
 * 表格在窄屏上按「首列标题 + 其余列键值」卡片化展示，避免横向滚动。
 */
@Composable
fun MarkdownContent(
    markdown: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface,
    mutedColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    accent: Color = RoseRed,
) {
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        blocks.forEach { block ->
            when (block) {
                is MarkdownBlock.Heading -> {
                    val size = when (block.level) {
                        2 -> 20.sp
                        3 -> 17.sp
                        else -> 15.sp
                    }
                    MarkdownInlineText(
                        text = block.text,
                        color = textColor,
                        accent = accent,
                        fontSize = size,
                        lineHeight = (size.value * 1.35f).sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                is MarkdownBlock.Paragraph -> MarkdownInlineText(
                    text = block.text,
                    color = mutedColor,
                    accent = accent,
                )

                is MarkdownBlock.BulletList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        block.items.forEach { item ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("•", color = accent, fontSize = 14.sp, lineHeight = 22.sp)
                                MarkdownInlineText(
                                    text = item,
                                    color = mutedColor,
                                    accent = accent,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                is MarkdownBlock.OrderedList -> {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        block.items.forEachIndexed { index, item ->
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = "${index + 1}.",
                                    color = accent,
                                    fontSize = 14.sp,
                                    lineHeight = 22.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                MarkdownInlineText(
                                    text = item,
                                    color = mutedColor,
                                    accent = accent,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }

                is MarkdownBlock.Quote -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(accent.copy(alpha = 0.10f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                    ) {
                        MarkdownInlineText(
                            text = block.text,
                            color = textColor,
                            accent = accent,
                        )
                    }
                }

                is MarkdownBlock.Table -> {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        block.rows.forEach { row ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
                                        RoundedCornerShape(10.dp),
                                    )
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (row.isNotEmpty()) {
                                    MarkdownInlineText(
                                        text = row[0],
                                        color = textColor,
                                        accent = accent,
                                        fontSize = 14.sp,
                                        lineHeight = 21.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                for (col in 1 until block.headers.size) {
                                    val value = row.getOrElse(col) { "" }
                                    if (value.isBlank()) continue
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = "${block.headers[col]}：",
                                            color = mutedColor,
                                            fontSize = 13.sp,
                                            lineHeight = 20.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        MarkdownInlineText(
                                            text = value,
                                            color = mutedColor,
                                            accent = accent,
                                            fontSize = 13.sp,
                                            lineHeight = 20.sp,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                MarkdownBlock.Divider -> HorizontalDivider(
                    color = mutedColor.copy(alpha = 0.22f),
                )
            }
        }
    }
}

@Composable
private fun MarkdownInlineText(
    text: String,
    color: Color,
    accent: Color,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = 14.sp,
    lineHeight: TextUnit = 22.sp,
    fontWeight: FontWeight = FontWeight.Normal,
) {
    Text(
        text = buildInlineAnnotatedString(text, color, accent),
        color = color,
        fontSize = fontSize,
        lineHeight = lineHeight,
        fontWeight = fontWeight,
        modifier = modifier,
    )
}

private fun buildInlineAnnotatedString(text: String, color: Color, accent: Color): AnnotatedString {
    return buildAnnotatedString {
        var last = 0
        for (match in inlineTokenRegex.findAll(text)) {
            if (match.range.first > last) {
                append(text.substring(last, match.range.first))
            }
            val token = match.value
            when {
                token.startsWith("**") && token.endsWith("**") -> {
                    withStyle(
                        SpanStyle(
                            fontWeight = FontWeight.Bold,
                            color = color,
                            textDecoration = TextDecoration.Underline,
                        )
                    ) {
                        append(token.substring(2, token.length - 2))
                    }
                }

                token.startsWith("[") -> {
                    val split = token.indexOf("](")
                    if (split > 0) {
                        val label = token.substring(1, split)
                        val url = token.substring(split + 2, token.length - 1)
                        if (isSafeLink(url)) {
                            withLink(
                                LinkAnnotation.Url(
                                    url = url,
                                    styles = TextLinkStyles(
                                        style = SpanStyle(
                                            color = accent,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    )
                                )
                            ) {
                                append(label)
                            }
                        } else {
                            append(token)
                        }
                    } else {
                        append(token)
                    }
                }

                else -> {
                    var url = token
                    val suffix = StringBuilder()
                    while (url.isNotEmpty() && url.last() in ".,;:!?，。；：！？、)") {
                        suffix.insert(0, url.last())
                        url = url.dropLast(1)
                    }
                    if (isSafeLink(url)) {
                        withLink(
                            LinkAnnotation.Url(
                                url = url,
                                styles = TextLinkStyles(
                                    style = SpanStyle(
                                        color = accent,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                )
                            )
                        ) {
                            append(url)
                        }
                        append(suffix.toString())
                    } else {
                        append(token)
                    }
                }
            }
            last = match.range.last + 1
        }
        if (last < text.length) {
            append(text.substring(last))
        }
    }
}

private fun isSafeLink(url: String): Boolean =
    url.startsWith("https://", ignoreCase = true) ||
        url.startsWith("http://", ignoreCase = true) ||
        url.startsWith("mailto:", ignoreCase = true)

private fun parseMarkdown(markdown: String): List<MarkdownBlock> {
    val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val blocks = mutableListOf<MarkdownBlock>()
    var i = 0
    while (i < lines.size) {
        val trimmed = lines[i].trim()
        if (trimmed.isEmpty()) {
            i++
            continue
        }

        if (trimmed.startsWith("|") && i + 1 < lines.size && isTableSeparator(lines[i + 1])) {
            val headers = splitTableRow(trimmed)
            i += 2
            val rows = mutableListOf<List<String>>()
            while (i < lines.size && lines[i].trim().startsWith("|")) {
                rows.add(splitTableRow(lines[i].trim()))
                i++
            }
            blocks.add(MarkdownBlock.Table(headers, rows))
            continue
        }

        if (trimmed.startsWith("#### ")) {
            blocks.add(MarkdownBlock.Heading(4, trimmed.removePrefix("#### ")))
            i++
            continue
        }
        if (trimmed.startsWith("### ")) {
            blocks.add(MarkdownBlock.Heading(3, trimmed.removePrefix("### ")))
            i++
            continue
        }
        if (trimmed.startsWith("## ")) {
            blocks.add(MarkdownBlock.Heading(2, trimmed.removePrefix("## ")))
            i++
            continue
        }
        if (dividerRegex.matches(trimmed)) {
            blocks.add(MarkdownBlock.Divider)
            i++
            continue
        }
        if (trimmed.startsWith("> ")) {
            val parts = mutableListOf<String>()
            while (i < lines.size && lines[i].trim().startsWith("> ")) {
                parts.add(lines[i].trim().removePrefix("> "))
                i++
            }
            blocks.add(MarkdownBlock.Quote(parts.joinToString("\n")))
            continue
        }
        if (trimmed.startsWith("- ") || trimmed.startsWith("* ")) {
            val items = mutableListOf<String>()
            while (i < lines.size) {
                val item = lines[i].trim()
                if (!item.startsWith("- ") && !item.startsWith("* ")) break
                items.add(item.drop(2))
                i++
            }
            blocks.add(MarkdownBlock.BulletList(items))
            continue
        }
        if (orderedItemRegex.containsMatchIn(trimmed)) {
            val items = mutableListOf<String>()
            while (i < lines.size) {
                val item = lines[i].trim()
                if (!orderedItemRegex.containsMatchIn(item)) break
                items.add(item.replaceFirst(orderedItemRegex, ""))
                i++
            }
            blocks.add(MarkdownBlock.OrderedList(items))
            continue
        }

        val paragraph = mutableListOf<String>()
        while (i < lines.size && !isBlockStart(lines, i)) {
            paragraph.add(lines[i].trim())
            i++
        }
        if (paragraph.isNotEmpty()) {
            blocks.add(MarkdownBlock.Paragraph(paragraph.joinToString("\n")))
        }
    }
    return blocks
}

private fun isBlockStart(lines: List<String>, index: Int): Boolean {
    val line = lines[index].trim()
    return line.isEmpty() ||
        line.startsWith("## ") ||
        line.startsWith("### ") ||
        line.startsWith("#### ") ||
        line.startsWith("> ") ||
        line.startsWith("- ") ||
        line.startsWith("* ") ||
        orderedItemRegex.containsMatchIn(line) ||
        dividerRegex.matches(line) ||
        (line.startsWith("|") && index + 1 < lines.size && isTableSeparator(lines[index + 1]))
}

private fun isTableSeparator(line: String): Boolean = tableSeparatorRegex.matches(line.trim())

private fun splitTableRow(line: String): List<String> {
    var inner = line.trim()
    if (inner.startsWith("|")) inner = inner.drop(1)
    if (inner.endsWith("|")) inner = inner.dropLast(1)
    val cells = mutableListOf<String>()
    val current = StringBuilder()
    var i = 0
    while (i < inner.length) {
        if (inner[i] == '\\' && i + 1 < inner.length && inner[i + 1] == '|') {
            current.append('|')
            i += 2
            continue
        }
        if (inner[i] == '|') {
            cells.add(current.toString().trim())
            current.setLength(0)
        } else {
            current.append(inner[i])
        }
        i++
    }
    cells.add(current.toString().trim())
    return cells
}
