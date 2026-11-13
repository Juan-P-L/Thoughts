package com.thoughts.app.feature.transform

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.thoughts.app.domain.ai.AiSourceDraft
import com.thoughts.app.domain.ai.GeneratedNoteDraft
import com.thoughts.app.domain.ai.GeneratedNoteRepository
import com.thoughts.app.domain.ai.SUMMARY_PROMPT_TEMPLATE_VERSION
import com.thoughts.app.domain.ai.SelectionSummaryGenerator
import com.thoughts.app.domain.ai.SummaryEvent
import com.thoughts.app.domain.ai.SummaryFailure
import com.thoughts.app.domain.ai.SummaryPhase
import com.thoughts.app.domain.ai.SummaryRequest
import com.thoughts.app.domain.ai.SummarySource
import com.thoughts.app.domain.model.AiAction
import com.thoughts.app.domain.model.AiJob
import com.thoughts.app.domain.model.AiJobState
import com.thoughts.app.domain.model.AiScope
import com.thoughts.app.domain.repository.AiRepository
import com.thoughts.app.domain.repository.NoteRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Owns one summarize prompt session: loading the source snapshot, the AI Job lifecycle, the
 * coalesced streaming preview, and the optional save as a Generated Note.
 *
 * The ViewModel never imports `ai` or `data`; the model runs behind
 * [SelectionSummaryGenerator] and persistence behind the repositories. The in-memory preview is the
 * only draft until the user taps Save; stopping or leaving discards it and writes no AI Result.
 *
 * Streamed deltas are buffered and flushed to [uiState] every [coalesceMillis] so the whole screen is
 * not recomposed once per token. The final body is flushed synchronously on completion.
 */
class TransformPromptViewModel(
  private val sourceNoteIds: List<Long>,
  private val presetId: String,
  generatedTitle: String,
  language: String,
  private val llmModelVersion: String?,
  private val noteRepository: NoteRepository,
  private val aiRepository: AiRepository,
  private val generatedNoteRepository: GeneratedNoteRepository,
  private val generator: SelectionSummaryGenerator,
  private val clock: () -> Long = System::currentTimeMillis,
  private val coalesceMillis: Long = DEFAULT_COALESCE_MILLIS,
) : ViewModel() {

  private val _uiState = MutableStateFlow(TransformPromptUiState())
  val uiState: StateFlow<TransformPromptUiState> = _uiState.asStateFlow()

  /** Captured at the action boundary, before any asynchronous source loading. */
  private data class ExecutionInputs(val language: String, val generatedTitle: String)
  private var execution = ExecutionInputs(language, generatedTitle)

  private val draftBuffer = StringBuilder()
  private var pendingDraft = false
  private var streamJob: Job? = null
  private var flushJob: Job? = null
  private var jobId: Long? = null
  private var jobCreatedAt: Long = 0L
  private var sourceSnapshot: List<SummarySource> = emptyList()
  private var sawFirstDelta = false

  /** Runs the single best-effort cancellation write after [onCleared] cancels the view scope. */
  private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  init {
    val preset = TransformPreset.fromId(presetId) ?: TransformPreset.DEFAULT
    if (preset != TransformPreset.SUMMARIZE) {
      _uiState.value =
        TransformPromptUiState(
          phase = TransformPromptPhase.UNSUPPORTED_PRESET,
          preset = preset,
          sourceCount = sourceNoteIds.size,
        )
    } else {
      _uiState.value =
        TransformPromptUiState(
          phase = TransformPromptPhase.PREPARING,
          preset = preset,
          sourceCount = sourceNoteIds.size,
        )
      launchGeneration(execution)
    }
  }

  /** True when the preview may be edited; only the completed state accepts edits. */
  fun onDraftChange(text: String) {
    if (!_uiState.value.isEditable) return
    _uiState.update { it.copy(draftMarkdown = text) }
  }

  /** Stops an in-flight generation and keeps the prompt open with `Try again` / `Discard`. */
  fun stop() {
    if (!_uiState.value.canStop) return
    cancelStream(markCancelled = true)
  }

  /** Starts a new execution with current UI inputs; running work and drafts are never retargeted. */
  fun retry(language: String, generatedTitle: String) {
    if (!_uiState.value.canRetry) return
    streamJob?.cancel()
    flushJob?.cancel()
    resetGeneration()
    _uiState.update {
      it.copy(
        phase = TransformPromptPhase.PREPARING,
        draftMarkdown = "",
        completedParts = 0,
        totalParts = 0,
        failure = null,
        emptyReason = null,
        savedNoteId = null,
        saveInProgress = false,
      )
    }
    launchGeneration(ExecutionInputs(language, generatedTitle))
  }

  /**
   * Saves the edited preview as a Generated Note with provenance. Only valid in the completed
   * state; the repository performs one transaction and schedules indexing.
   */
  fun save() {
    val state = _uiState.value
    val currentJobId = jobId ?: return
    if (!state.canSave) return
    val body = state.draftMarkdown
    val title = execution.generatedTitle
    if (body.isBlank()) return
    _uiState.update { it.copy(saveInProgress = true) }
    viewModelScope.launch {
      try {
        val draft =
          GeneratedNoteDraft(
            jobId = currentJobId,
            title = title,
            bodyMarkdown = body,
            sources =
              sourceSnapshot.map { source ->
                AiSourceDraft(
                  noteId = source.noteId,
                  noteTitle = source.title,
                  excerpt = source.bodyMarkdown,
                )
              },
            createdAt = clock(),
          )
        val note = generatedNoteRepository.save(draft)
        _uiState.update {
          it.copy(phase = TransformPromptPhase.SAVED, savedNoteId = note.id, saveInProgress = false)
        }
      } catch (_: Exception) {
        // Leave the completed preview in place so the user can retry the save.
        _uiState.update { it.copy(saveInProgress = false) }
      }
    }
  }

  /**
   * Drops the preview before popping. A running stream is cancelled and its job marked
   * `CANCELLED`; nothing is persisted.
   */
  fun discard() {
    if (_uiState.value.isStreaming) cancelStream(markCancelled = true)
  }

  /** The route's back handler: stop an in-flight stream, then pop. */
  fun onBack() {
    discard()
  }

  override fun onCleared() {
    streamJob?.cancel()
    flushJob?.cancel()
    val currentJobId = jobId
    if (currentJobId != null && _uiState.value.isStreaming) {
      val createdAt = jobCreatedAt
      val ids = sourceSnapshot.map { it.noteId }
      cleanupScope.launch {
        runCatching {
          aiRepository.updateJob(
            buildJob(
              jobId = currentJobId,
              createdAt = createdAt,
              sourceNoteIds = ids,
              state = AiJobState.CANCELLED,
              error = null,
            ),
          )
        }
      }
    }
  }

  private fun launchGeneration(inputs: ExecutionInputs) {
    execution = inputs
    streamJob =
      viewModelScope.launch {
        loadAndGenerate(inputs)
      }
  }

  private suspend fun loadAndGenerate(inputs: ExecutionInputs) {
    val loaded =
      sourceNoteIds.mapNotNull { id -> noteRepository.get(id) }.filter { it.deletedAt == null }
    val kept = loaded.filter { it.bodyMarkdown.isNotBlank() }
    if (kept.isEmpty()) {
      val reason =
        if (loaded.isNotEmpty()) EmptySourcesReason.NO_CONTENT else EmptySourcesReason.MISSING
      _uiState.update {
        it.copy(
          phase = TransformPromptPhase.EMPTY_SOURCES,
          emptyReason = reason,
          sourceCount = 0,
        )
      }
      return
    }

    sourceSnapshot =
      kept.map { note ->
        SummarySource(noteId = note.id, title = note.title, bodyMarkdown = note.bodyMarkdown)
      }
    _uiState.update { it.copy(sourceCount = kept.size) }

    val now = clock()
    runCatching { aiRepository.failIncompleteJobs(now, INTERRUPTED_ERROR) }

    val job =
      try {
        aiRepository.createJob(
          AiJob(
            action = AiAction.SUMMARIZE,
            scope = AiScope.SELECTION,
            sourceNoteIds = kept.map { it.id },
            presetId = TransformPreset.SUMMARIZE.id,
            llmModelVersion = llmModelVersion,
            promptTemplateVersion = SUMMARY_PROMPT_TEMPLATE_VERSION,
            createdAt = now,
            state = AiJobState.GENERATING,
          ),
        )
      } catch (_: Exception) {
        _uiState.update { it.copy(phase = TransformPromptPhase.FAILED, failure = SummaryFailure.GENERATION_FAILED) }
        return
      }
    jobId = job.id
    jobCreatedAt = job.createdAt

    try {
      generator.generate(SummaryRequest(sources = sourceSnapshot, language = inputs.language)).collect { event ->
        handleEvent(event)
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      finishFailed(SummaryFailure.GENERATION_FAILED)
    }
  }

  private suspend fun handleEvent(event: SummaryEvent) {
    when (event) {
      is SummaryEvent.Stage -> {
        when (event.phase) {
          SummaryPhase.PREPARING ->
            _uiState.update { it.copy(phase = TransformPromptPhase.PREPARING) }
          SummaryPhase.SUMMARIZING_PART ->
            _uiState.update {
              it.copy(
                phase = TransformPromptPhase.SUMMARIZING_PART,
                completedParts = event.completed,
                totalParts = event.total,
              )
            }
          SummaryPhase.WRITING_FINAL ->
            _uiState.update { it.copy(phase = TransformPromptPhase.WRITING_FINAL) }
        }
      }

      is SummaryEvent.Delta -> {
        if (event.text.isEmpty()) return
        if (!sawFirstDelta) {
          sawFirstDelta = true
          updateJobState(AiJobState.STREAMING)
        }
        draftBuffer.append(event.text)
        pendingDraft = true
        scheduleFlush()
      }

      is SummaryEvent.Completed -> {
        flushJob?.cancel()
        pendingDraft = false
        draftBuffer.clear()
        _uiState.update {
          it.copy(
            phase = TransformPromptPhase.COMPLETED,
            draftMarkdown = event.markdown,
            completedParts = 0,
            totalParts = 0,
            failure = null,
          )
        }
        updateJobState(AiJobState.COMPLETED)
      }

      is SummaryEvent.Failed -> finishFailed(event.reason)
    }
  }

  private suspend fun finishFailed(failure: SummaryFailure) {
    flushJob?.cancel()
    draftBuffer.clear()
    pendingDraft = false
    _uiState.update {
      it.copy(
        phase = TransformPromptPhase.FAILED,
        draftMarkdown = "",
        failure = failure,
      )
    }
    updateJobState(AiJobState.FAILED, error = failure.name)
  }

  /**
   * Debounced flush: the first delta schedules one update after [coalesceMillis]; later deltas in the
   * same window join it. There is never a permanently scheduled tick, so tests and idle frames stay
   * quiet while a stream is paused.
   */
  private fun scheduleFlush() {
    if (flushJob?.isActive == true) return
    flushJob =
      viewModelScope.launch {
        delay(coalesceMillis)
        flushDraft()
      }
  }

  private fun flushDraft() {
    if (!pendingDraft) return
    pendingDraft = false
    val text = draftBuffer.toString()
    _uiState.update { it.copy(draftMarkdown = text) }
  }

  private fun cancelStream(markCancelled: Boolean) {
    streamJob?.cancel()
    flushJob?.cancel()
    draftBuffer.clear()
    pendingDraft = false
    if (markCancelled) {
      _uiState.update {
        it.copy(phase = TransformPromptPhase.CANCELLED, draftMarkdown = "", failure = null)
      }
      viewModelScope.launch { updateJobState(AiJobState.CANCELLED) }
    }
  }

  private suspend fun updateJobState(state: AiJobState, error: String? = null) {
    val currentJobId = jobId ?: return
    val ids = sourceSnapshot.map { it.noteId }
    runCatching {
      aiRepository.updateJob(
        buildJob(
          jobId = currentJobId,
          createdAt = jobCreatedAt,
          sourceNoteIds = ids,
          state = state,
          error = error,
        ),
      )
    }
  }

  private fun resetGeneration() {
    jobId = null
    jobCreatedAt = 0L
    sourceSnapshot = emptyList()
    sawFirstDelta = false
    draftBuffer.clear()
    pendingDraft = false
    flushJob = null
  }

  private fun buildJob(
    jobId: Long,
    createdAt: Long,
    sourceNoteIds: List<Long>,
    state: AiJobState,
    error: String?,
  ): AiJob =
    AiJob(
      id = jobId,
      action = AiAction.SUMMARIZE,
      scope = AiScope.SELECTION,
      sourceNoteIds = sourceNoteIds,
      presetId = TransformPreset.SUMMARIZE.id,
      llmModelVersion = llmModelVersion,
      promptTemplateVersion = SUMMARY_PROMPT_TEMPLATE_VERSION,
      createdAt = createdAt,
      state = state,
      error = error,
    )

  class Factory(
    private val sourceNoteIds: List<Long>,
    private val presetId: String,
    private val generatedTitle: String,
    private val language: String,
    private val llmModelVersion: String?,
    private val noteRepository: NoteRepository,
    private val aiRepository: AiRepository,
    private val generatedNoteRepository: GeneratedNoteRepository,
    private val generator: SelectionSummaryGenerator,
    private val clock: () -> Long = System::currentTimeMillis,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      TransformPromptViewModel(
        sourceNoteIds = sourceNoteIds,
        presetId = presetId,
        generatedTitle = generatedTitle,
        language = language,
        llmModelVersion = llmModelVersion,
        noteRepository = noteRepository,
        aiRepository = aiRepository,
        generatedNoteRepository = generatedNoteRepository,
        generator = generator,
        clock = clock,
      ) as T
  }

  private companion object {
    const val DEFAULT_COALESCE_MILLIS = 50L
    const val INTERRUPTED_ERROR = "interrupted"
  }
}
