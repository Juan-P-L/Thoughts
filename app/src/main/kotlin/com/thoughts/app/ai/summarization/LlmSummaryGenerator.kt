package com.thoughts.app.ai.summarization

import android.util.Log
import com.thoughts.app.ai.prompting.PromptNote
import com.thoughts.app.ai.prompting.SummaryPrompt
import com.thoughts.app.ai.prompting.SourceSummaryMarkdown
import com.thoughts.app.ai.prompting.SummaryBodyStream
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
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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
 * Sequential source-isolated summarization. A request never contains distinct source notes.
 * Oversized sources are mapped/reduced within themselves; only each final body is streamed.
 * App-owned headings preserve ordered identity, including unrelated sources. Any later-source
 * failure aborts the whole result through the existing failure event (the UI clears its draft).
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
    val sources = request.sources.filter { it.bodyMarkdown.isNotBlank() }
    if (sources.isEmpty()) {
      emit(SummaryEvent.Failed(SummaryFailure.NO_CONTENT))
      return@flow
    }
    var mapSteps = 0
    var firstTokenMillis = -1L
    val result = StringBuilder()
    try {
      val sectioned = sources.size > 1
      for ((sourceIndex, source) in sources.withIndex()) {
        currentCoroutineContext().ensureActive()
        val note = PromptNote(source.title, source.bodyMarkdown)
        val singlePrompt = SummaryPrompt.singlePassPrompt(listOf(note), request.language)
        val finalPrompt =
          if (SummaryPrompt.fitsSinglePass(listOf(note)) &&
            SummaryPrompt.fitsRequest(singlePrompt, request.language, SummaryPrompt.OUTPUT_RESERVE_TOKENS)
          ) {
            singlePrompt
          } else {
            val bodyBudget = SummaryPrompt.mapBodyBudget(note.title, request.language)
            check(bodyBudget > 0) { "No source input budget remains" }
            val segments = SummaryPrompt.mapSegments(note, request.language)
            var partials = buildList {
              for ((index, segment) in segments.withIndex()) {
                currentCoroutineContext().ensureActive()
                emit(SummaryEvent.Stage(SummaryPhase.SUMMARIZING_PART, index + 1, segments.size))
                val prompt = SummaryPrompt.mapPrompt(listOf(PromptNote(note.title, segment)), request.language)
                add(collectText(budgetedRequest(request, prompt, SummaryPrompt.MAP_OUTPUT_TOKENS)))
                mapSteps++
              }
            }
            var level = 0
            while (!SummaryPrompt.fitsRequest(
                SummaryPrompt.synthesisPrompt(partials, request.language),
                request.language,
                SummaryPrompt.OUTPUT_RESERVE_TOKENS,
              )
            ) {
              check(level++ < SummaryPrompt.MAX_MAP_LEVELS) { "Source reduction budget exhausted" }
              val groups = groupSummaries(partials, request.language)
              check(groups.size < partials.size) { "Source reduction cannot make bounded progress" }
              partials = buildList {
                for (group in groups) {
                  currentCoroutineContext().ensureActive()
                  val prompt = SummaryPrompt.reducePrompt(group, request.language)
                  add(collectText(budgetedRequest(request, prompt, SummaryPrompt.MAP_OUTPUT_TOKENS)))
                  mapSteps++
                }
              }
            }
            SummaryPrompt.synthesisPrompt(partials, request.language)
          }

        emit(SummaryEvent.Stage(SummaryPhase.WRITING_FINAL))
        val heading = if (sectioned) {
          (if (result.isNotEmpty()) "\n\n" else "") +
            SourceSummaryMarkdown.heading(sourceIndex + 1, source.title, request.language) + "\n\n"
        } else ""
        val formatter = SummaryBodyStream(heading, sectioned) { text ->
          result.append(text)
          emit(SummaryEvent.Delta(text))
        }
        var rawChars = 0
        engine.generate(budgetedRequest(request, finalPrompt, SummaryPrompt.OUTPUT_RESERVE_TOKENS))
          .collect { delta ->
            if (delta.isEmpty()) return@collect
            if (firstTokenMillis < 0 && delta.isNotBlank()) {
              firstTokenMillis = (System.nanoTime() - startedAt) / 1_000_000
            }
            rawChars += delta.length
            check(rawChars <= SummaryPrompt.maxCharsForTokens(SummaryPrompt.OUTPUT_RESERVE_TOKENS)) {
              "Source output exceeded its request budget"
            }
            formatter.push(delta)
          }
        formatter.finish()
      }
      currentCoroutineContext().ensureActive()
      val elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000
      metrics.recordSummary(firstTokenMillis, elapsedMillis, sources.size, mapSteps)
      emit(SummaryEvent.Completed(result.toString(), firstTokenMillis, elapsedMillis))
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: LlmUnavailableException) {
      emit(SummaryEvent.Failed(SummaryFailure.MODEL_UNAVAILABLE))
    } catch (_: Exception) {
      emit(SummaryEvent.Failed(SummaryFailure.GENERATION_FAILED))
    }
  }

  private fun budgetedRequest(
    summary: SummaryRequest,
    prompt: String,
    outputTokens: Int,
  ): LanguageModelRequest {
    check(SummaryPrompt.fitsRequest(prompt, summary.language, outputTokens)) {
      "Rendered request exceeds the context budget"
    }
    if (outputTokens == SummaryPrompt.MAP_OUTPUT_TOKENS) {
      check(SummaryPrompt.fitsIntermediate(prompt, summary.language)) {
        "Rendered intermediate request exceeds its input budget"
      }
    }
    return LanguageModelRequest(
      systemInstruction = SummaryPrompt.systemInstruction(summary.language),
      prompt = prompt,
      maxOutputTokens = outputTokens,
      temperature = 0.0,
    )
  }

  private suspend fun collectText(request: LanguageModelRequest): String {
    val builder = StringBuilder()
    engine.generate(request).collect { delta ->
      builder.append(delta)
      check(builder.length <= SummaryPrompt.maxCharsForTokens(request.maxOutputTokens)) {
        "Intermediate output exceeded its request budget"
      }
    }
    return builder.toString().trim().also {
      check(it.isNotEmpty()) { "The model returned an empty result" }
    }
  }

  /** Greedy, rendered-prompt bounded grouping of partials from ONE source only. */
  private fun groupSummaries(partials: List<String>, language: String): List<List<String>> {
    val groups = mutableListOf<List<String>>()
    var current = mutableListOf<String>()
    for (partial in partials) {
      val candidate = current + partial
      if (!SummaryPrompt.fitsIntermediate(SummaryPrompt.reducePrompt(candidate, language), language)) {
        check(current.isNotEmpty()) { "A source partial cannot fit a reduce request" }
        groups.add(current)
        current = mutableListOf()
      }
      check(SummaryPrompt.fitsIntermediate(SummaryPrompt.reducePrompt(listOf(partial), language), language)) {
        "A source partial cannot fit a reduce request"
      }
      current.add(partial)
    }
    if (current.isNotEmpty()) groups.add(current)
    return groups
  }
}
