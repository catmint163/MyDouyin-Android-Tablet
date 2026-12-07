package dev.margbug.mydouyin.ui.components

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import dev.margbug.mydouyin.core.CoreManager

private val douyinEmojiToken = Regex("""\[([^\[\]\r\n]{1,24})]|【([^【】\r\n]{1,24})】""")

@Composable
internal fun DouyinEmojiText(
    text: String,
    emojis: Map<String, String>,
    style: TextStyle,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    prefix: AnnotatedString = AnnotatedString(""),
    prefixContent: Map<String, InlineTextContent> = emptyMap()
) {
    val inline = prefixContent.toMutableMap()
    val annotated = buildAnnotatedString {
        append(prefix)
        var start = 0
        if (emojis.isNotEmpty()) for (match in douyinEmojiToken.findAll(text)) {
            val name = match.groupValues[1].ifBlank { match.groupValues[2] }
            val url = emojis[name] ?: continue
            append(text.substring(start, match.range.first))
            val key = "emoji:$name"
            if (key !in inline) {
                inline[key] = InlineTextContent(Placeholder(1.2.em, 1.2.em, PlaceholderVerticalAlign.TextCenter)) {
                    var failed by remember(url) { mutableStateOf(false) }
                    if (failed) {
                        Text(match.value, maxLines = 1, overflow = TextOverflow.Clip, style = style)
                    } else {
                        AsyncImage(CoreManager.imageUrl("dy", url), "表情 $name", modifier = Modifier.fillMaxSize(),
                            onError = { failed = true })
                    }
                }
            }
            appendInlineContent(key, match.value)
            start = match.range.last + 1
        }
        append(text.substring(start))
    }
    Text(annotated, modifier = modifier, style = style, inlineContent = inline,
        maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}
