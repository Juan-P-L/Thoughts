package com.thoughts.app.accessibility

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.TextFieldValue
import com.thoughts.app.ai.download.PinnedModelPacks
import com.thoughts.app.domain.ai.AskSource
import com.thoughts.app.domain.index.*
import com.thoughts.app.domain.model.*
import com.thoughts.app.domain.setup.*
import com.thoughts.app.feature.ai.*
import com.thoughts.app.feature.askai.*
import com.thoughts.app.feature.notes.*
import com.thoughts.app.feature.settings.*
import com.thoughts.app.feature.transform.*
import com.thoughts.app.ui.ai.AiSetupScreen
import com.thoughts.app.ui.askai.AskAiScreen
import com.thoughts.app.ui.notes.*
import com.thoughts.app.ui.settings.SettingsScreen
import com.thoughts.app.ui.theme.ThoughtsTheme
import com.thoughts.app.ui.transform.*
import kotlinx.coroutines.delay

/** Debug-only, in-memory review fixture. Never reads notes, writes packs or runs inference. */
class AccessibilityReviewActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    setContent { ThoughtsTheme { Review() } }
  }
}

@Composable
private fun Review() {
  var screen by remember { mutableStateOf("Notes") }
  var menu by remember { mutableStateOf(false) }
  val screens = listOf("Notes", "Editor", "Selection", "Summary", "Ask AI", "Setup", "Settings")
  val packs = PinnedModelPacks.PRODUCTION.map { it.toModelPack(ModelPackState.INSTALLED, 1) }
  val ready = deriveAiReadiness(packs, IndexManifest(embeddingModelId = PinnedModelPacks.PRODUCTION.first { it.role == ModelPackRole.EMBEDDING }.version,
    chunkingVersion=1, lexicalScorerVersion=1, hnswIndexVersion=1))
  val missing = deriveAiReadiness(emptyList(), null)
  val setup = AiSetupUiState(ready, buildModelPackRows(PinnedModelPacks.PRODUCTION, ready,
    ModelPackDownloadStatus.Idle, false), true, false, ModelPackDownloadStatus.Idle, false,
    EngineWarmupPhase.Warm, EngineWarmupPhase.Warm, null)
  val note = Note(id=1, title="Review fixture", bodyMarkdown="The review is on Friday.",
    origin=NoteOrigin.USER, createdAt=1, updatedAt=1, indexState=IndexState.INDEXED)
  val item = NoteListItem(note, emptyList())
  var editor by remember { mutableStateOf(NoteEditorUiState(noteId=1, isLoading=false,
    title=TextFieldValue(note.title), body=TextFieldValue(note.bodyMarkdown))) }
  var selected by remember { mutableStateOf(false) }
  var deleted by remember { mutableStateOf(false) }
  var query by remember { mutableStateOf("") }
  var checked by remember { mutableStateOf(false) }
  var downloading by remember { mutableStateOf(false) }
  var summary by remember { mutableStateOf(TransformPromptUiState(phase=TransformPromptPhase.CANCELLED,
    sourceCount=1)) }
  var ask by remember { mutableStateOf(AskAiUiState()) }
  var run by remember { mutableStateOf(LibraryReindexState()) }
  LaunchedEffect(summary.phase) {
    if (summary.isStreaming) { delay(4000); summary=summary.copy(phase=TransformPromptPhase.COMPLETED,
      draftMarkdown="The review is on Friday.") }
  }
  LaunchedEffect(ask.phase) {
    if (ask.isRunning) { delay(4000); ask=ask.copy(phase=AskPhase.ANSWERED, answer="The review is on Friday.",
      sources=listOf(AskSource(1, note.title, listOf(1), note.bodyMarkdown))) }
  }
  Column(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
    Box {
      TextButton(onClick={menu=true}) { Text("Review fixture: $screen") }
      DropdownMenu(expanded=menu, onDismissRequest={menu=false}) {
        screens.forEach { name -> DropdownMenuItem(text={Text(name)}, onClick={screen=name;menu=false}) }
      }
    }
    Box(Modifier.weight(1f)) {
      when(screen) {
        "Notes" -> NotesScreen(NotesUiState(notes=listOf(item),
          visibleNotes=if(deleted || !note.title.contains(query,true)) emptyList() else listOf(item),
          searchQuery=query, hasSearchTerms=query.isNotBlank(), isLoading=false,
          pendingDelete=if(deleted) PendingDelete(1,note.title) else null),
          {screen="Settings"}, {screen="Editor"}, {screen="Editor"}, {deleted=true}, {}, {},
          onSearchQueryChange={query=it}, onUndoDelete={deleted=false}, onPendingDeleteDismissed={})
        "Editor" -> NoteEditorScreen(editor, {screen="Notes"},
          {editor=editor.copy(title=it)}, {editor=editor.copy(body=it)}, {editor=editor.copy(tagInput=it)},
          {}, {}, {editor=editor.copy(isPreview=it)}, {editor=editor.copy(body=com.thoughts.app.ui.notes.markdown.MarkdownEditing.apply(editor.body,it))})
        "Selection" -> TransformScreen(TransformSelectionUiState(notes=listOf(item),
          selectedNoteIds=if(selected) setOf(1) else emptySet(), isLoading=false),
          AiGateState(AiCapability.TRANSFORM, ready.transform, EngineWarmupPhase.Warm),
          {selected=!selected}, {selected=true}, {selected=false}, {screen="Summary"}, {screen="Setup"}, {})
        "Summary" -> TransformPromptScreen(summary, {summary=summary.copy(draftMarkdown=it)},
          {summary=summary.copy(phase=TransformPromptPhase.CANCELLED)},
          {summary=summary.copy(phase=TransformPromptPhase.SAVED, savedNoteId=1)},
          {summary=summary.copy(phase=TransformPromptPhase.WRITING_FINAL)}, {screen="Notes"},
          {screen="Setup"}, {screen="Editor"}, {screen="Selection"})
        "Ask AI" -> AskAiScreen(setup, {screen="Setup"}, {}, session=ask,
          onQuestionChange={ask=ask.copy(composer=it)},
          onSubmit={ask=ask.copy(question=ask.composer, phase=AskPhase.GENERATING)},
          onStop={ask=ask.copy(phase=AskPhase.CANCELLED)}, onClear={ask=AskAiUiState()},
          onToggleSources={ask=ask.copy(sourcesExpanded=!ask.sourcesExpanded)}, onOpenSource={screen="Editor"})
        "Setup" -> AiSetupScreen(setup.copy(readiness=missing, licenseAccepted=false, licenseChecked=checked, sessionActive=downloading,
          packs=buildModelPackRows(PinnedModelPacks.PRODUCTION, missing, ModelPackDownloadStatus.Idle, false)),
          {screen="Settings"}, {checked=it}, {downloading=true}, {downloading=false}, {}, {screen="Notes"})
        "Settings" -> SettingsScreen(ready, {screen="Notes"}, onOpenAiSetup={screen="Setup"},
          indexState=IndexSettingsState(loading=false, counts=IndexCounts(1,0,0,1,0), run=run),
          onReindex={run=LibraryReindexState(ReindexPhase.RUNNING,1)},
          onCancelReindex={run=LibraryReindexState(ReindexPhase.CANCELLED,1)})
      }
    }
  }
}