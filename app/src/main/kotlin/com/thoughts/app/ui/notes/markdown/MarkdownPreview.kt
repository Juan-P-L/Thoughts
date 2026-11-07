package com.thoughts.app.ui.notes.markdown

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.thoughts.app.R

/**
 * Read-only renderer for the supported Markdown subset. Links are styled text, not navigation, and
 * checkboxes are glyphs, not interactive controls.
 */
@Composable
fun MarkdownPreview(text: String, modifier: Modifier = Modifier) {
  val blocks = remember(text) { MarkdownParser.parse(text) }

  Column(
    modifier = modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
    verticalArrangement = Arrangement.spacedBy(10.dp),
  ) {
    if (blocks.isEmpty()) {
      Text(
        text = stringResource(R.string.note_preview_empty),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    } else {
      blocks.forEach { block -> MarkdownBlockView(block) }
    }
  }
}

@Composable
private fun MarkdownBlockView(block: MarkdownBlock) {
  when (block) {
    is MarkdownBlock.Heading -> {
      val style: TextStyle =
        when (block.level) {
          1 -> MaterialTheme.typography.headlineLarge
          2 -> MaterialTheme.typography.headlineMedium
          3 -> MaterialTheme.typography.headlineSmall
          4 -> MaterialTheme.typography.titleLarge
          5 -> MaterialTheme.typography.titleMedium
          else -> MaterialTheme.typography.titleSmall
        }
      Text(
        text = inlineText(block.text),
        style = style,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxWidth(),
      )
    }

    is MarkdownBlock.Paragraph -> {
      Text(
        text = inlineText(block.text),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurface,
      )
    }

    is MarkdownBlock.ListItem -> {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
      ) {
        val marker =
          when {
            block.checked != null -> if (block.checked) "☑" else "☐"
            block.ordered -> "${block.number ?: 1}."
            else -> "•"
          }
        Text(
          text = marker,
          style = MaterialTheme.typography.bodyLarge,
          color =
            if (block.checked == true) {
              MaterialTheme.colorScheme.primary
            } else {
              MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
        Text(
          text = inlineText(block.text),
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
    }

    is MarkdownBlock.CodeBlock -> {
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
      ) {
        Text(
          text = block.code,
          modifier = Modifier.padding(12.dp),
          style = MaterialTheme.typography.bodyMedium,
          fontFamily = FontFamily.Monospace,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
    }
  }
}

@Composable
private fun inlineText(text: String): AnnotatedString {
  val linkColor = MaterialTheme.colorScheme.primary
  val codeBackground = MaterialTheme.colorScheme.surfaceContainerHigh
  return remember(text, linkColor, codeBackground) {
    buildAnnotatedString {
      MarkdownParser.parseInline(text).forEach { token ->
        when (token.style) {
          InlineStyle.PLAIN -> append(token.text)
          InlineStyle.BOLD -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(token.text) }
          InlineStyle.ITALIC -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(token.text) }
          InlineStyle.CODE ->
            withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBackground)) {
              append(token.text)
            }
          InlineStyle.LINK ->
            withStyle(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline)) {
              append(token.text)
            }
        }
      }
    }
  }
}
