package com.thoughts.app.feature.askai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.thoughts.app.domain.ai.AskAnswerGenerator
import com.thoughts.app.domain.ai.AskEvent
import com.thoughts.app.domain.ai.AskFailure
import com.thoughts.app.domain.ai.AskRequest
import com.thoughts.app.domain.ai.AskStage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.launch

/** Entry-owned, memory-only exchange. Explicit navigation exits reset it; recreation does not. */
class AskAiViewModel(private val generator: AskAnswerGenerator) : ViewModel() {
  private val mutableState = MutableStateFlow(AskAiUiState())
  val uiState = mutableState.asStateFlow()
  private var execution = 0L
  private var streamJob: Job? = null
  private var flushJob: Job? = null
  private val buffer = StringBuilder()

  fun editQuestion(text: String) {
    if (!mutableState.value.isRunning) mutableState.update { it.copy(composer = text) }
  }

  /** Readiness and language are supplied at the action, rather than captured in the factory. */
  fun submit(language: String, ready: Boolean) {
    val question = mutableState.value.composer.trim()
    if (!ready || question.isBlank() || mutableState.value.isRunning) return
    cancelExecution()
    val token = execution
    mutableState.value = AskAiUiState(question = question, language = language, phase = AskPhase.RETRIEVING)
    streamJob = viewModelScope.launch {
      flushJob = launch {
        while (true) {
          delay(50)
          if (isCurrent(token)) mutableState.update { it.copy(answer = buffer.toString()) }
        }
      }
      try {
        generator.generate(AskRequest(question, language)).takeWhile { event ->
          if (isCurrent(token)) {
            when (event) {
              is AskEvent.Stage -> mutableState.update {
                it.copy(phase = if (event.stage == AskStage.RETRIEVING) AskPhase.RETRIEVING else AskPhase.GENERATING)
              }
              is AskEvent.Delta -> {
                buffer.append(event.text)
                mutableState.update { it.copy(phase = AskPhase.GENERATING) }
              }
              is AskEvent.Completed -> {
                if (event.markdown.isBlank()) fail(token, AskFailure.GENERATION)
                else mutableState.update { it.copy(answer = event.markdown, phase = AskPhase.ANSWERED) }
              }
              is AskEvent.Failed -> fail(token, event.reason)
            }
          }
          isCurrent(token)
        }.collect { }
        if (isCurrent(token)) fail(token, AskFailure.GENERATION)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        fail(token, AskFailure.GENERATION)
      } finally {
        // A superseded non-cooperative producer must not cancel the next execution's flush job.
        if (execution == token) flushJob?.cancel()
      }
    }
  }

  fun stop() {
    if (!mutableState.value.isRunning) return
    cancelExecution()
    mutableState.update { it.copy(answer = "", phase = AskPhase.CANCELLED, failure = null) }
  }

  fun clearSession() {
    cancelExecution()
    mutableState.value = AskAiUiState()
  }

  private fun isCurrent(token: Long) = execution == token && mutableState.value.isRunning

  private fun fail(token: Long, reason: AskFailure) {
    if (isCurrent(token)) mutableState.update { it.copy(answer = "", phase = AskPhase.FAILED, failure = reason) }
  }

  private fun cancelExecution() {
    execution++
    streamJob?.cancel()
    flushJob?.cancel()
    buffer.clear()
  }

  override fun onCleared() {
    cancelExecution()
    super.onCleared()
  }

  class Factory(private val generator: AskAnswerGenerator) : ViewModelProvider.Factory {
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      require(modelClass.isAssignableFrom(AskAiViewModel::class.java))
      @Suppress("UNCHECKED_CAST")
      return AskAiViewModel(generator) as T
    }
  }
}
