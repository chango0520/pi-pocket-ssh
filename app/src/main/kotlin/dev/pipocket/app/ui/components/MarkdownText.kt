package dev.pipocket.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pipocket.app.ui.theme.AppRadius
import dev.pipocket.app.ui.theme.SlateBorder
import dev.pipocket.app.ui.theme.SlateSurface
import dev.pipocket.app.ui.theme.SlateSurfaceHigh
import dev.pipocket.app.ui.theme.TextPrimary
import dev.pipocket.app.ui.theme.TextSecondary

private sealed interface MdSegment {
    data class Prose(val text: String) : MdSegment
    data class CodeBlock(val lang: String, val code: String) : MdSegment
}

/**
 * Fast, zero-dependency Markdown renderer tailored for streaming LLM replies.
 * Memoizes parsing and inline formatting so streaming updates stay smooth.
 */
@Composable
fun MarkdownText(
    text: String,
    modifier: Modifier = Modifier,
) {
    val segments = remember(text) { splitMarkdown(text) }
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        segments.forEach { segment ->
            when (segment) {
                is MdSegment.Prose -> {
                    val trimmed = segment.text.trimEnd('\n')
                    if (trimmed.isNotEmpty()) {
                        val formatted = remember(trimmed) { formatInlineMarkdown(trimmed) }
                        Text(
                            text = formatted,
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                            color = TextPrimary,
                        )
                    }
                }

                is MdSegment.CodeBlock -> CodeBlockCard(segment.lang, segment.code)
            }
        }
    }
}

@Composable
private fun CodeBlockCard(lang: String, code: String) {
    val clipboard = LocalClipboardManager.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AppRadius.md))
            .background(SlateSurface)
            .border(1.dp, SlateBorder, RoundedCornerShape(AppRadius.md)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(SlateSurfaceHigh.copy(alpha = 0.7f))
                .padding(horizontal = 12.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = lang.ifBlank { "code" },
                fontSize = 11.sp,
                color = TextSecondary,
                fontFamily = FontFamily.Monospace,
            )
            IconButton(
                onClick = { clipboard.setText(AnnotatedString(code.trimEnd('\n'))) },
                modifier = Modifier.size(26.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = "复制代码",
                    tint = TextSecondary,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        Text(
            text = code.trimEnd('\n'),
            fontSize = 12.sp,
            lineHeight = 18.sp,
            fontFamily = FontFamily.Monospace,
            color = Color(0xFFE2E8F0),
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(12.dp),
        )
    }
}

private fun splitMarkdown(source: String): List<MdSegment> {
    val result = ArrayList<MdSegment>()
    val lines = source.split('\n')
    val prose = StringBuilder()
    var inFence = false
    var fenceLang = ""
    val code = StringBuilder()

    for (line in lines) {
        val trimmed = line.trimStart()
        if (trimmed.startsWith("```")) {
            if (!inFence) {
                if (prose.isNotEmpty()) {
                    result.add(MdSegment.Prose(prose.toString()))
                    prose.clear()
                }
                inFence = true
                fenceLang = trimmed.removePrefix("```").trim()
                code.clear()
            } else {
                result.add(MdSegment.CodeBlock(fenceLang, code.toString()))
                inFence = false
                fenceLang = ""
                code.clear()
            }
        } else if (inFence) {
            code.append(line).append('\n')
        } else {
            prose.append(line).append('\n')
        }
    }
    if (inFence && code.isNotEmpty()) {
        result.add(MdSegment.CodeBlock(fenceLang, code.toString()))
    } else if (prose.isNotEmpty()) {
        result.add(MdSegment.Prose(prose.toString()))
    }
    return result
}

private fun formatInlineMarkdown(text: String): AnnotatedString = buildAnnotatedString {
    val lines = text.split('\n')
    lines.forEachIndexed { lineIdx, rawLine ->
        val isHeading = rawLine.startsWith("# ") || rawLine.startsWith("## ") || rawLine.startsWith("### ")
        val line = when {
            isHeading -> rawLine.trimStart('#', ' ')
            rawLine.startsWith("- ") -> "•  ${rawLine.removePrefix("- ")}"
            rawLine.startsWith("* ") -> "•  ${rawLine.removePrefix("* ")}"
            else -> rawLine
        }
        val startOffset = length
        var i = 0
        while (i < line.length) {
            when {
                line.startsWith("**", i) -> {
                    val end = line.indexOf("**", i + 2)
                    if (end > i + 2) {
                        val s = length
                        append(line.substring(i + 2, end))
                        addStyle(SpanStyle(fontWeight = FontWeight.Bold), s, length)
                        i = end + 2
                    } else {
                        append("**")
                        i += 2
                    }
                }
                line[i] == '`' -> {
                    val end = line.indexOf('`', i + 1)
                    if (end > i + 1) {
                        val s = length
                        append(line.substring(i + 1, end))
                        addStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = SlateSurfaceHigh,
                                color = Color(0xFF7DD3FC),
                            ),
                            s,
                            length,
                        )
                        i = end + 1
                    } else {
                        append('`')
                        i++
                    }
                }
                else -> {
                    append(line[i])
                    i++
                }
            }
        }
        if (isHeading) {
            addStyle(SpanStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp), startOffset, length)
        }
        if (lineIdx < lines.lastIndex) append('\n')
    }
}
