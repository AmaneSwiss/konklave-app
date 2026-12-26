package io.github.amaneswiss.konklave.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.BlockQuote
import org.commonmark.node.BulletList
import org.commonmark.node.Code
import org.commonmark.node.Emphasis
import org.commonmark.node.FencedCodeBlock
import org.commonmark.node.HardLineBreak
import org.commonmark.node.Heading
import org.commonmark.node.HtmlBlock
import org.commonmark.node.HtmlInline
import org.commonmark.node.Image
import org.commonmark.node.IndentedCodeBlock
import org.commonmark.node.Link
import org.commonmark.node.Node
import org.commonmark.node.OrderedList
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.StrongEmphasis
import org.commonmark.node.Text as Words
import org.commonmark.node.ThematicBreak
import org.commonmark.parser.Parser

/** What a model has written, taken apart once. */
@Immutable
class Written(internal val blocks: List<Node>)

private val parser: Parser = Parser.builder().extensions(listOf(TablesExtension.create())).build()

fun read(text: String) = Written(parser.parse(text).children())

private fun Node.children(): List<Node> = generateSequence(firstChild) { it.next }.toList()

@Composable
fun Markdown(text: String, modifier: Modifier = Modifier) = Markdown(remember(text) { read(text) }, modifier)

@Composable
fun Markdown(written: Written, modifier: Modifier = Modifier) =
    Column(modifier, Arrangement.spacedBy(10.dp)) { written.blocks.forEach { Block(it) } }

val mono = TextStyle(fontFamily = FontFamily.Monospace)

@Composable
private fun Block(node: Node) {
    val body = MaterialTheme.typography.bodyLarge
    when (node) {
        is Heading -> Text(inline(node), Modifier.padding(top = 4.dp).semantics { heading() }, fontWeight = FontWeight.SemiBold,
            style = if (node.level <= 1) MaterialTheme.typography.titleLarge else if (node.level == 2) MaterialTheme.typography.titleMedium else body)
        is FencedCodeBlock -> Source(node.literal.trimEnd('\n'))
        is IndentedCodeBlock -> Source(node.literal.trimEnd('\n'))
        is HtmlBlock -> Text(node.literal, style = body)
        is BlockQuote -> Row(Modifier.height(IntrinsicSize.Min)) {
            Box(Modifier.width(3.dp).fillMaxHeight().background(palette.line))
            Column(Modifier.padding(start = 10.dp), Arrangement.spacedBy(8.dp)) { node.children().forEach { Block(it) } }
        }
        is BulletList -> Items(node) { "•" }
        is OrderedList -> Items(node) { "${(node.markerStartNumber ?: 1) + it}." }
        is ThematicBreak -> HorizontalDivider(color = palette.line)
        is TableBlock -> Table(node)
        else -> Text(inline(node), style = body)
    }
}

@Composable
private fun Items(list: Node, mark: (Int) -> String) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    list.children().forEachIndexed { i, item ->
        Row {
            Text(mark(i), Modifier.widthIn(min = 20.dp).padding(end = 6.dp), color = palette.muted, style = MaterialTheme.typography.bodyLarge)
            Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) { item.children().forEach { Block(it) } }
        }
    }
}

/** Lines of code keep their length, so it scrolls sideways. */
@Composable
fun Source(text: String, modifier: Modifier = Modifier) {
    val shape = MaterialTheme.shapes.extraSmall
    Box(modifier.fillMaxWidth().clip(shape).background(palette.sunk).border(1.dp, palette.line, shape).horizontalScroll(rememberScrollState()).padding(10.dp)) {
        Text(text, style = MaterialTheme.typography.bodySmall.merge(mono))
    }
}

/** Columns are as wide as their content, up to a limit. */
@Composable
private fun Table(table: Node) {
    val rows = table.children().flatMap { it.children() }.filterIsInstance<TableRow>().map { row -> row.children().filterIsInstance<TableCell>() }
    val width = rows.maxOfOrNull { it.size } ?: return
    Row(Modifier.horizontalScroll(rememberScrollState()).border(1.dp, palette.line, MaterialTheme.shapes.extraSmall)) {
        val lines = rows.map { row -> row.map { inline(it) } }
        // Rows only line up if every cell is one line high, so long texts get a wide column of their own.
        for (column in 0 until width) {
            Column(Modifier.width(IntrinsicSize.Max)) {
                lines.forEachIndexed { i, row ->
                    Text(row.getOrNull(column) ?: AnnotatedString(""), Modifier.fillMaxWidth().background(if (i == 0) palette.sunk else palette.sheet).padding(horizontal = 10.dp, vertical = 6.dp),
                        fontWeight = if (i == 0) FontWeight.SemiBold else null, softWrap = false, maxLines = 1, style = MaterialTheme.typography.bodyMedium)
                    if (i < lines.lastIndex) HorizontalDivider(color = palette.line)
                }
            }
        }
    }
}

@Composable
private fun inline(node: Node): AnnotatedString {
    val code = SpanStyle(fontFamily = FontFamily.Monospace, background = palette.sunk)
    val link = TextLinkStyles(SpanStyle(color = palette.agents[5], textDecoration = TextDecoration.Underline))
    return remember(node, code, link) { buildAnnotatedString { node.children().forEach { add(it, code, link) } } }
}

private fun AnnotatedString.Builder.add(node: Node, code: SpanStyle, link: TextLinkStyles) {
    val inside = { node.children().forEach { add(it, code, link) } }
    when (node) {
        is Words -> append(node.literal)
        is Code -> withStyle(code) { append(node.literal) }
        is Emphasis -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { inside() }
        is StrongEmphasis -> withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { inside() }
        is SoftLineBreak -> append(' ')
        is HardLineBreak -> append('\n')
        is HtmlInline -> append(node.literal)
        // Files of the computer cannot be opened here, so only addresses become links.
        is Link -> if (Regex("(https?|mailto):.*", RegexOption.IGNORE_CASE).matches(node.destination)) {
            withLink(LinkAnnotation.Url(node.destination, link)) { inside() }
        } else inside()
        is Image -> inside()
        else -> inside()
    }
}
