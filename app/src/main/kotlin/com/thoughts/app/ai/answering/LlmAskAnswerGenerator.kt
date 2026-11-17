package com.thoughts.app.ai.answering

import com.thoughts.app.ai.prompting.AskPrompt
import com.thoughts.app.domain.ai.*
import com.thoughts.app.domain.inference.LlmEngine
import com.thoughts.app.domain.inference.LlmUnavailableException
import com.thoughts.app.domain.model.CURRENT_CHUNK_VERSION
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.repository.ChunkRepository
import com.thoughts.app.domain.repository.NoteRepository
import com.thoughts.app.domain.retrieval.HybridChunk
import com.thoughts.app.domain.retrieval.HybridRetriever
import com.thoughts.app.domain.retrieval.MAX_CHUNKS_PER_NOTE
import com.thoughts.app.domain.retrieval.MAX_CONTEXT_CHUNKS
import com.thoughts.app.domain.retrieval.MIN_HYBRID_SCORE
import java.security.MessageDigest
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** Stateless one-question pipeline. No result, question, source or job is persisted. */
@Singleton
class LlmAskAnswerGenerator @Inject constructor(
  private val retriever: HybridRetriever,
  private val notes: NoteRepository,
  private val chunks: ChunkRepository,
  private val engine: LlmEngine,
) : AskAnswerGenerator {
  override fun generate(request: AskRequest): Flow<AskEvent> = flow {
    var generating = false
    try {
      // Reject overlong questions before expensive query embedding as well as native generation.
      if (AskPrompt.prepare(request, emptyList()) == null) {
        emit(AskEvent.Failed(AskFailure.REQUEST_TOO_LONG)); return@flow
      }
      emit(AskEvent.Stage(AskStage.RETRIEVING))
      val hits = retriever.search(request.question).hits
      val currentNotes = notes.getByIds(hits.map { it.noteId }.distinct()).associateBy { it.id }
      val currentChunks = chunks.getByIds(hits.map { it.chunkId }.distinct()).associateBy { it.id }
      val perNote = mutableMapOf<Long, Int>()
      val valid = hits.distinctBy { it.chunkId }.filter { hit ->
        val note = currentNotes[hit.noteId]
        val chunk = currentChunks[hit.chunkId]
        note != null && chunk != null && note.deletedAt == null &&
          note.indexState in setOf(IndexState.CHUNKED, IndexState.INDEXED) &&
          hit.score.isFinite() && hit.score >= MIN_HYBRID_SCORE &&
          hit.noteId > 0 && hit.chunkId > 0 && hit.text.isNotBlank() &&
          chunk.noteId == note.id && chunk.indexVersion == CURRENT_CHUNK_VERSION &&
          chunk.ordinal == hit.ordinal && chunk.text == hit.text &&
          chunk.startOffset == hit.startOffset && chunk.endOffset == hit.endOffset &&
          chunk.startOffset >= 0 && chunk.endOffset > chunk.startOffset && chunk.endOffset <= note.bodyMarkdown.length &&
          note.bodyMarkdown.substring(chunk.startOffset, chunk.endOffset) == chunk.text &&
          chunk.contentHash == sha256(chunk.text)
      }.filter { hit ->
        val count = perNote.getOrDefault(hit.noteId, 0)
        if (count >= MAX_CHUNKS_PER_NOTE) false else { perNote[hit.noteId] = count + 1; true }
      }.take(MAX_CONTEXT_CHUNKS).map { it.copy(noteTitle = currentNotes.getValue(it.noteId).title) }
      val prepared = AskPrompt.prepare(request, valid)!!
      if (prepared.sources.isEmpty()) {
        emit(AskEvent.Completed(AskPrompt.refusal(request.language))); return@flow
      }
      generating = true
      emit(AskEvent.Stage(AskStage.GENERATING))
      val output = StringBuilder()
      engine.generate(prepared.request).collect { delta ->
        currentCoroutineContext().ensureActive()
        val bounded = delta.take((AskPrompt.OUTPUT_TOKENS * 4 - output.length).coerceAtLeast(0))
        if (bounded.isNotEmpty()) { output.append(bounded); emit(AskEvent.Delta(bounded)) }
      }
      val answer = output.toString().trim()
      if (answer.isBlank()) emit(AskEvent.Failed(AskFailure.GENERATION))
      else emit(AskEvent.Completed(answer, if (answer == AskPrompt.refusal(request.language)) emptyList() else prepared.sources))
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: LlmUnavailableException) {
      emit(AskEvent.Failed(AskFailure.UNAVAILABLE))
    } catch (_: Exception) {
      emit(AskEvent.Failed(if (generating) AskFailure.GENERATION else AskFailure.RETRIEVAL))
    }
  }.flowOn(Dispatchers.Default)

  private fun sha256(text: String): String = MessageDigest.getInstance("SHA-256")
    .digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
}
