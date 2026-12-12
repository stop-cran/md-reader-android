package io.github.stopcran.mdreader.reader

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp
import io.github.stopcran.mdreader.R
import io.github.stopcran.mdreader.core.markdown.InlineStyle
import io.github.stopcran.mdreader.core.markdown.MarkdownText

private class LinkLayout {
    var result: TextLayoutResult? = null
}

@Composable
internal fun ReaderText(
    content: MarkdownText,
    onOpen: (String) -> Unit,
    onCopy: (String) -> Unit,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    alignment: TextAlign = TextAlign.Start,
) {
    val layout = remember(content) { LinkLayout() }
    val currentOpen by rememberUpdatedState(onOpen)
    val currentCopy by rememberUpdatedState(onCopy)
    val text = annotatedText(content)
    val actions = content.links.flatMap { link ->
        listOf(
            CustomAccessibilityAction(stringResource(R.string.open_link, link.target)) {
                currentOpen(link.target)
                true
            },
            CustomAccessibilityAction(stringResource(R.string.copy_link, link.target)) {
                currentCopy(link.target)
                true
            },
        )
    }
    val configuration = LocalViewConfiguration.current
    val longPressOnly = remember(configuration) {
        object : ViewConfiguration by configuration {
            override val doubleTapTimeoutMillis: Long = 0
        }
    }
    CompositionLocalProvider(LocalViewConfiguration provides longPressOnly) {
        SelectionContainer {
            Text(
                text = text,
                style = style,
                textAlign = alignment,
                inlineContent = imagePlaceholders(content),
                modifier = modifier.semantics { customActions = actions }.pointerInput(content) {
                    detectMarkdownLinks(
                        { linkAt(it, layout.result, content.links) }, { currentOpen(it) }, { currentCopy(it) },
                    )
                },
                onTextLayout = { layout.result = it },
            )
        }
    }
}

@Composable
private fun annotatedText(content: MarkdownText): AnnotatedString {
    val colors = MaterialTheme.colorScheme
    return remember(content, colors) {
        AnnotatedString.Builder(content.text).apply {
            content.styles.forEach { range ->
                val style = when (range.style) {
                    InlineStyle.EMPHASIS -> SpanStyle(fontStyle = FontStyle.Italic)
                    InlineStyle.STRONG -> SpanStyle(fontWeight = FontWeight.Bold)
                    InlineStyle.STRIKETHROUGH -> SpanStyle(textDecoration = TextDecoration.LineThrough)
                    InlineStyle.CODE -> SpanStyle(fontFamily = FontFamily.Monospace, background = colors.surfaceVariant)
                }
                addStyle(style, range.start, range.end)
            }
            content.links.forEach { link ->
                addStyle(
                    SpanStyle(color = colors.primary, textDecoration = TextDecoration.Underline),
                    link.start, link.end,
                )
            }
            content.images.forEach { image ->
                addStringAnnotation(
                    "androidx.compose.foundation.text.inlineContent", "${image.offset}", image.offset, image.offset + 1,
                )
            }
        }.toAnnotatedString()
    }
}

@Composable
private fun imagePlaceholders(content: MarkdownText): Map<String, InlineTextContent> =
    content.images.associate { image ->
        val description = stringResource(R.string.image_placeholder, image.alt.ifEmpty { image.target })
        "${image.offset}" to InlineTextContent(
            Placeholder(120.sp, 40.sp, PlaceholderVerticalAlign.Center),
        ) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant)) {
                Text(description, style = MaterialTheme.typography.labelSmall, maxLines = 2)
            }
        }
    }
