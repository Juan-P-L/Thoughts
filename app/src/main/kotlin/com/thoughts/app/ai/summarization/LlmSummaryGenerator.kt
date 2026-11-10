package com.thoughts.app.ai.summarization

import android.util.Log
import com.thoughts.app.ai.prompting.PromptNote
import com.thoughts.app.ai.prompting.SummaryPrompt
import com.thoughts.app.domain.ai.SelectionSummaryGenerator
import com.thoughts.app.domain.ai.SummaryEvent
import com.thoughts.app.domain.ai.SummaryFailure
import com.thoughts.app.domain.ai.SummaryPhase
import com.thoughts.app.domain.ai.SummaryRequest
import com.thoughts.app.domain.ai.SummarySource
import com.thoughts.app.domain.inference.LanguageModelRequest
import com.thoughts.app.domain.inference.LlmEngine
import com.thoughts.app.domain.inference.LlmUnavailableException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow

/** Records generation metrics without note content. Implemented in the `ai` layer. */
fun interface SummaryMetricsLogger {
  fun recordSummary(firstTokenMillis: Long, elapsedMillis: Long, sourceCount: Int, mapSteps: Int)
}

/** Production logger; logs only numeric metrics and never note text. */
class AndroidSummaryMetricsLogger @Inject constructor() : SummaryMetricsLogger {
  override fun recordSummary(
    firstTokenMillis: Long,
    elapsedMillis: Long,
    sourceCount: Int,
    mapSteps: Int,
  ) {
    Log.i(
      TAG,
      "first_token_ms=$firstTokenMillis elapsed_ms=$elapsedMillis " +
        "source_count=$sourceCount map_steps=$mapSteps",
    )
  }

  private companion object {
    const val TAG = "LlmSummary"
  }
}

/**
 * Single-pass or map-reduce summarizer.
 *
 * Short selections stream one prompt. Long selections are packed into whole-note map groups (an
 * oversized note is split into paragraph/sentence segments), each group is summarized without
 * streaming, partial summaries are reduced while they still exceed the input budget (bounded to
 * [SummaryPrompt.MAX_MAP_LEVELS]), and only the final synthesis is streamed. A map failure aborts
 * with [SummaryFailure.GENERATION_FAILED]; no partial result is completed.
 */
@Singleton
class LlmSummaryGenerator
@Inject
constructor(
  private val engine: LlmEngine,
  private val metrics: SummaryMetricsLogger,
) : SelectionSummaryGenerator {

  override fun generate(request: SummaryRequest): Flow<SummaryEvent> = flow {
    val startedAt = System.nanoTime()
    emit(SummaryEvent.Stage(SummaryPhase.PREPARING))

    val notes = request.sources.mapNotNull { it.toPromptNote() }
    if (notes.isEmpty()) {
      emit(SummaryEvent.Failed(SummaryFailure.NO_CONTENT))
      return@flow
    }

    try {
      if (SummaryPrompt.fitsSinglePass(notes)) {
        emit(SummaryEvent.Stage(SummaryPhase.WRITING_FINAL))
        val final = streamFinal(startedAt, request, SummaryPrompt.singlePassPrompt(notes, request.language))
        complete(startedAt, request.sources.size, mapSteps = 0, final = final)
        return@flow
      }

      val groups = groupNotes(notes)
      val summaries = mutableListOf<String>()
      var mapSteps = 0
      groups.forEachIndexed { index, group ->
        emit(SummaryEvent.Stage(SummaryPhase.SUMMARIZING_PART, index + 1, groups.size))
        val prompt = SummaryPrompt.mapPrompt(group, request.language)
        summaries += collectText(
          request.copyPrompt(prompt, SummaryPrompt.MAP_OUTPUT_TOKENS),
        )
        mapSteps++
      }

      var reduceLevel = 0
      var current: List<String> = summaries
      while (
        SummaryPrompt.estimateNotesTokens(current.map { PromptNote("Part", it) }) >
          SummaryPrompt.SINGLE_PASS_INPUT_TOKENS && reduceLevel < SummaryPrompt.MAX_MAP_LEVELS
      ) {
        val reduceGroups = groupSummaries(current)
        if (reduceGroups.size >= current.size) break
        current =
          reduceGroups.map { group ->
            val prompt = SummaryPrompt.reducePrompt(group, request.language)
            val reduced = collectText(request.copyPrompt(prompt, SummaryPrompt.MAP_OUTPUT_TOKENS))
            mapSteps++
            reduced
          }
        reduceLevel++
      }

      emit(SummaryEvent.Stage(SummaryPhase.WRITING_FINAL))
      val final = streamFinal(startedAt, request, SummaryPrompt.synthesisPrompt(current, request.language))
      complete(startedAt, request.sources.size, mapSteps, final)
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: LlmUnavailableException) {
      emit(SummaryEvent.Failed(SummaryFailure.MODEL_UNAVAILABLE))
    } catch (_: Exception) {
      emit(SummaryEvent.Failed(SummaryFailure.GENERATION_FAILED))
    }
  }

  private suspend fun kotlinx.coroutines.flow.FlowCollector<SummaryEvent>.streamFinal(
    generationStart: Long,
    request: SummaryRequest,
    prompt: String,
  ): FinalStream {
    val builder = StringBuilder()
    var firstTokenMillis = -1L
    engine
      .generate(
        LanguageModelRequest(
          systemInstruction = SummaryPrompt.systemInstruction(request.language),
          prompt = prompt,
          maxOutputTokens = SummaryPrompt.OUTPUT_RESERVE_TOKENS,
        ),
      )
      .collect { delta ->
        if (delta.isEmpty()) return@collect
        if (firstTokenMillis < 0) {
          firstTokenMillis = (System.nanoTime() - generationStart) / 1_000_000
        }
        builder.append(delta)
        emit(SummaryEvent.Delta(delta))
      }
    val markdown = builder.toString().trim()
    if (markdown.isEmpty()) throw EmptyGenerationException()
    return FinalStream(markdown, firstTokenMillis)
  }

  private suspend fun kotlinx.coroutines.flow.FlowCollector<SummaryEvent>.complete(
    generationStart: Long,
    sourceCount: Int,
    mapSteps: Int,
    final: FinalStream,
  ) {
    val elapsedMillis = (System.nanoTime() - generationStart) / 1_000_000
    metrics.recordSummary(final.firstTokenMillis, elapsedMillis, sourceCount, mapSteps)
    emit(SummaryEvent.Completed(final.markdown, final.firstTokenMillis, elapsedMillis))
  }

  private suspend fun collectText(request: LanguageModelRequest): String {
    val builder = StringBuilder()
    engine.generate(request).collect { builder.append(it) }
    val text = builder.toString().trim()
    if (text.isEmpty()) throw EmptyGenerationException()
    return text
  }

  private fun groupNotes(notes: List<PromptNote>): List<List<PromptNote>> {
    val units =
      notes.flatMap { note ->
        if (SummaryPrompt.estimateNoteTokens(note) <= SummaryPrompt.MAP_INPUT_TOKENS) {
          listOf(note)
        } else {
          val titleTokens =
            SummaryPrompt.NOTE_OVERHEAD_TOKENS + SummaryPrompt.estimateTokens(note.title)
          val bodyBudget = (SummaryPrompt.MAP_INPUT_TOKENS - titleTokens).coerceAtLeast(64)
          SummaryPrompt.segmentBody(note.bodyMarkdown, bodyBudget).mapIndexed { index, segment ->
            PromptNote("${note.title} (part ${index + 1})", segment)
          }
        }
      }

    val groups = mutableListOf<List<PromptNote>>()
    var current = mutableListOf<PromptNote>()
    for (unit in units) {
      if (
        current.isNotEmpty() &&
          SummaryPrompt.estimateNotesTokens(current + unit) > SummaryPrompt.MAP_INPUT_TOKENS
      ) {
        groups.add(current)
        current = mutableListOf()
      }
      current.add(unit)
    }
    if (current.isNotEmpty()) groups.add(current)
    return groups.ifEmpty { listOf(notes) }
  }

  private fun groupSummaries(summaries: List<String>): List<List<String>> {
    val groups = mutableListOf<List<String>>()
    var current = mutableListOf<String>()
    var currentTokens = 0
    for (summary in summaries) {
      val tokens = SummaryPrompt.NOTE_OVERHEAD_TOKENS + SummaryPrompt.estimateTokens(summary)
      if (current.isNotEmpty() && currentTokens + tokens > SummaryPrompt.MAP_INPUT_TOKENS) {
        groups.add(current)
        current = mutableListOf()
        currentTokens = 0
      }
      current.add(summary)
      currentTokens += tokens
    }
    if (current.isNotEmpty()) groups.add(current)
    return groups
  }

  private fun SummaryRequest.copyPrompt(prompt: String, maxOutputTokens: Int) =
    LanguageModelRequest(
      systemInstruction = SummaryPrompt.systemInstruction(language),
      prompt = prompt,
      maxOutputTokens = maxOutputTokens,
    )

  private fun SummarySource.toPromptNote(): PromptNote? {
    if (bodyMarkdown.isBlank()) return null
    val safeTitle = title.trim().ifBlank { "Untitled note" }
    return PromptNote(safeTitle, bodyMarkdown)
  }

  private data class FinalStream(val markdown: String, val firstTokenMillis: Long)

  private class EmptyGenerationException : Exception("The model returned an empty result")
}
