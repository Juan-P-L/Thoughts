package com.thoughts.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest

@Preview(name = "320dp-1-3x", widthDp = 320, heightDp = 800, fontScale = 1.3f)
@Preview(name = "320dp-2x", widthDp = 320, heightDp = 800, fontScale = 2f)
annotation class AccessiblePhone

@PreviewTest @AccessiblePhone @Composable fun AccessibleNotes() = NotesPopulatedLightPreview()
@PreviewTest @AccessiblePhone @Composable fun AccessibleEditor() = EditorWithTagsPreview()
@PreviewTest @AccessiblePhone @Composable fun AccessibleSelection() = TransformSelectionSelectedPreview()
@PreviewTest @AccessiblePhone @Composable fun AccessibleSummary() = SummaryPromptCompletedPreview()
@PreviewTest @AccessiblePhone @Composable fun AccessibleAsk() = AskSourcesExpandedPreview()
@PreviewTest @AccessiblePhone @Composable fun AccessibleSetup() = AiSetupNotesOnlyPreview()
@PreviewTest @AccessiblePhone @Composable fun AccessibleSettings() = SettingsFailedPreview()