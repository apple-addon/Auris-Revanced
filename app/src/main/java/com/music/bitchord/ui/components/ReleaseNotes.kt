package com.music.bitchord.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em

/** One paragraph of a release's notes: [heading] 1 to 6 or 0, and what stands before it in a list, a dot or a number. */
internal data class NoteLine(val text: String, val heading: Int = 0, val mark: String? = null, val depth: Int = 0)

private val HEADING = Regex("""^ {0,3}(#{1,6})\s+(.*?)\s*#*$""")
private val ITEM = Regex("""^(\s*)([-*+]|\d{1,3}[.)])\s+(.*)$""")
private val RULE = Regex("""^\s*([-*_])(\s*\1){2,}\s*$""")

/** What GitHub's notes use of Markdown: headings, lists and paragraphs; lines without a gap between them are one paragraph. */
internal fun noteLines(notes: String): List<NoteLine> {
    val lines = mutableListOf<NoteLine>()
    var open = false
    for (raw in notes.lines()) {
        val line = raw.trimEnd()
        val heading = HEADING.matchEntire(line)
        val item = ITEM.matchEntire(line)
        when {
            line.isBlank() || RULE.matches(line) -> open = false
            heading != null -> {
                lines += NoteLine(heading.groupValues[2], heading = heading.groupValues[1].length)
                open = false
            }
            item != null -> {
                val (space, mark, text) = item.destructured
                lines += NoteLine(text, mark = if (mark[0].isDigit()) mark.replace(')', '.') else "•", depth = space.replace("\t", "    ").length / 2)
                open = true
            }
            open -> lines[lines.lastIndex] = lines.last().let { it.copy(text = it.text + (if (it.text.endsWith("\\")) "\n" else " ") + line.trim()) }
            else -> {
                lines += NoteLine(line.trim())
                open = true
            }
        }
    }
    return lines
}

private val INLINE = Regex("""\\([\\`*_{}\[\]()#+\-.!~>|])|`([^`]+)`|!?\[([^\]]*)]\(([^)\s]+)[^)]*\)|(https?://[^\s<>)]*[^\s<>).,;:!?])|(\*\*|__)(?=\S)(.+?)(?<=\S)\6|~~(.+?)~~|(?<![\w*])([*_])(?=\S)(.+?)(?<=\S)\9(?!\w)""")

/** Bold, italic, struck, code and links inside a paragraph. */
internal fun noteText(text: String): AnnotatedString = buildAnnotatedString {
    var at = 0
    for (found in INLINE.findAll(text)) {
        append(text.substring(at, found.range.first))
        at = found.range.last + 1
        val g = found.groupValues
        when {
            g[1].isNotEmpty() -> append(g[1])
            g[2].isNotEmpty() -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(g[2]) }
            g[4].isNotEmpty() -> link(g[4]) { append(noteText(g[3].ifEmpty { g[4] })) }
            g[5].isNotEmpty() -> link(g[5]) { append(g[5]) }
            g[7].isNotEmpty() -> withStyle(SpanStyle(fontWeight = FontWeight.W700)) { append(noteText(g[7])) }
            g[8].isNotEmpty() -> withStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) { append(noteText(g[8])) }
            g[10].isNotEmpty() -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(noteText(g[10])) }
        }
    }
    append(text.substring(at))
}

private fun AnnotatedString.Builder.link(address: String, text: AnnotatedString.Builder.() -> Unit) {
    if (!address.startsWith("http")) return text()
    withLink(LinkAnnotation.Url(address, TextLinkStyles(SpanStyle(textDecoration = TextDecoration.Underline)))) { text() }
}

@Composable
internal fun ReleaseNotes(notes: String, style: TextStyle, modifier: Modifier = Modifier) {
    val lines = remember(notes) { noteLines(notes).map { it to noteText(it.text) } }
    val ink = MaterialTheme.colorScheme.onSurface
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        lines.forEach { (line, text) ->
            Row(Modifier.padding(start = (line.depth * 12).dp)) {
                line.mark?.let { Text(it, Modifier.padding(end = 8.dp), color = ink, style = style) }
                Text(
                    text,
                    color = ink,
                    style = if (line.heading == 0) style else style.copy(
                        fontSize = style.fontSize * (if (line.heading <= 2) 1.25f else 1.1f),
                        lineHeight = 1.3.em,
                        fontWeight = FontWeight.W700,
                    ),
                )
            }
        }
    }
}
