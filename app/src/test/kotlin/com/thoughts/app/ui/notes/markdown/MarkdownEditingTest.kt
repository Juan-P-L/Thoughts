package com.thoughts.app.ui.notes.markdown

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownEditingTest {

  @Test
  fun boldWrapsAnEmptySelectionAndPlacesTheCursorInside() {
    val result = MarkdownEditing.apply(TextFieldValue(""), MarkdownFormat.BOLD)

    assertEquals("****", result.text)
    assertEquals(TextRange(2), result.selection)
  }

  @Test
  fun boldWrapsTheSelectedText() {
    val value = TextFieldValue("hello world", selection = TextRange(6, 11))

    val result = MarkdownEditing.apply(value, MarkdownFormat.BOLD)

    assertEquals("hello **world**", result.text)
    assertEquals(TextRange(8, 13), result.selection)
  }

  @Test
  fun italicUsesSingleMarkers() {
    val value = TextFieldValue("hello", selection = TextRange(0, 5))

    val result = MarkdownEditing.apply(value, MarkdownFormat.ITALIC)

    assertEquals("*hello*", result.text)
  }

  @Test
  fun linkWrapsTheSelectionAndSelectsTheUrlPlaceholder() {
    val value = TextFieldValue("see docs", selection = TextRange(4, 8))

    val result = MarkdownEditing.apply(value, MarkdownFormat.LINK)

    assertEquals("see [docs](url)", result.text)
    assertEquals("url", result.text.substring(result.selection.min, result.selection.max))
  }

  @Test
  fun bulletPrefixesTheCurrentLine() {
    val value = TextFieldValue("Milk\nEggs", selection = TextRange(5))

    val result = MarkdownEditing.apply(value, MarkdownFormat.BULLET)

    assertEquals("Milk\n- Eggs", result.text)
  }

  @Test
  fun checklistPrefixesEverySelectedLine() {
    val value = TextFieldValue("Milk\nEggs", selection = TextRange(0, 9))

    val result = MarkdownEditing.apply(value, MarkdownFormat.CHECKLIST)

    assertEquals("- [ ] Milk\n- [ ] Eggs", result.text)
  }

  @Test
  fun bulletWorksOnAnEmptyBody() {
    val result = MarkdownEditing.apply(TextFieldValue(""), MarkdownFormat.BULLET)

    assertEquals("- ", result.text)
    assertEquals(TextRange(2), result.selection)
  }
}
