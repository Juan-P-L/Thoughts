package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.repository.ChunkRepository
import com.thoughts.app.domain.repository.IndexManifestRepository
import com.thoughts.app.domain.repository.NoteRepository
import kotlinx.coroutines.CancellationException

/** What one indexing pass did. */
enum class IndexOutcome {
  /** Missing or deleted note; nothing was read or written. */
  SKIPPED,
  /** The body was blank, so chunks were cleared and the note is [IndexState.NOT_INDEXED]. */
  NOT_INDEXED,
  /** Chunks, hashes and the chunking version are current; embeddings are still pending. */
  CHUNKED,
  /** An editor save landed during the pass; the editor's newer state wins. */
  SUPERSEDED,
  /** The pass failed and the note was marked [IndexState.FAILED]. */
  FAILED,
}

data class IndexResult(val outcome: IndexOutcome, val chunkCount: Int = 0)

/**
 * Chunk-stage indexing for one note.
 *
 * The transitions are `STALE -> INDEXING -> CHUNKED` (or `NOT_INDEXED` for a blank body), never
 * [IndexState.INDEXED]: embeddings and lexical metadata do not exist yet. Every state write uses
 * [NoteRepository.setIndexStateIfBodyUnchanged], so a save that lands during a pass rejects the
 * stale write instead of overwriting the editor. The use case never throws into the scheduler;
 * cancellation is rethrown so the surrounding scope can stop cleanly.
 */
class IndexNoteUseCase(
  private val noteRepository: NoteRepository,
  private val chunkRepository: ChunkRepository,
  private val indexManifestRepository: IndexManifestRepository,
  private val chunker: NoteChunker,
  private val clock: () -> Long = System::currentTimeMillis,
) {

  suspend operator fun invoke(noteId: Long): IndexResult {
    return try { execute(noteId) }
    catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { IndexResult(IndexOutcome.FAILED) }
  }
  private suspend fun execute(noteId: Long): IndexResult {
    val note = noteRepository.get(noteId) ?: return IndexResult(IndexOutcome.SKIPPED)
    if (note.deletedAt != null) return IndexResult(IndexOutcome.SKIPPED)
    val body = note.bodyMarkdown

    if (body.isBlank()) return clearChunks(noteId, body)

    noteRepository.setIndexStateIfBodyUnchanged(noteId, body, IndexState.INDEXING)
      ?: return IndexResult(IndexOutcome.SUPERSEDED)

    return try {
      val chunks = chunker.chunk(noteId, body)

      // Cheap pre-check so a superseded pass does not replace the chunks; the compare-and-set after
      // the write closes the remaining race window.
      val current = noteRepository.get(noteId)
      if (current == null || current.deletedAt != null || current.bodyMarkdown != body) {
        return IndexResult(IndexOutcome.SUPERSEDED)
      }

      chunkRepository.replaceForNote(noteId, chunks)
      if (noteRepository.setIndexStateIfBodyUnchanged(noteId, body, IndexState.CHUNKED) == null) {
        return IndexResult(IndexOutcome.SUPERSEDED)
      }
      recordChunkManifest()
      IndexResult(IndexOutcome.CHUNKED, chunkCount = chunks.size)
    } catch (cancellation: CancellationException) {
      throw cancellation
    } catch (_: Exception) {
      val updated = noteRepository.setIndexStateIfBodyUnchanged(noteId, body, IndexState.FAILED)
      IndexResult(if (updated != null) IndexOutcome.FAILED else IndexOutcome.SUPERSEDED)
    }
  }

  private suspend fun clearChunks(noteId: Long, body: String): IndexResult =
    try {
      chunkRepository.deleteForNote(noteId)
      val updated =
        noteRepository.setIndexStateIfBodyUnchanged(noteId, body, IndexState.NOT_INDEXED)
      IndexResult(
        if (updated == null) IndexOutcome.SUPERSEDED else IndexOutcome.NOT_INDEXED,
      )
    } catch (cancellation: CancellationException) {
      throw cancellation
    } catch (_: Exception) {
      val updated = noteRepository.setIndexStateIfBodyUnchanged(noteId, body, IndexState.FAILED)
      IndexResult(if (updated == null) IndexOutcome.SUPERSEDED else IndexOutcome.FAILED)
    }

  /**
   * Updates only chunk-stage metadata. Pending embedding/lexical/HNSW markers are preserved; the
   * empty string and version 0 explicitly mean "not built yet".
   */
  private suspend fun recordChunkManifest() {
    indexManifestRepository.update { existing ->
      IndexManifest(
        embeddingModelId = existing?.embeddingModelId ?: "",
        chunkingVersion = NoteChunker.CHUNKER_VERSION,
        lexicalScorerVersion = existing?.lexicalScorerVersion ?: 0,
        hnswIndexVersion = existing?.hnswIndexVersion ?: 0,
        lastFullIndexAt = existing?.lastFullIndexAt,
        lastIndexedNoteAt = clock(),
      )
    }
  }
}
