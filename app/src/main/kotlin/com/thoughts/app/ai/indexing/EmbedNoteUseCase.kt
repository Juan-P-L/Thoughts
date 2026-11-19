package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS
import com.thoughts.app.domain.embedding.EMBEDDING_MODEL_ID
import com.thoughts.app.domain.embedding.EmbeddingInput
import com.thoughts.app.domain.embedding.EmbeddingRole
import com.thoughts.app.domain.embedding.EmbeddingUnavailableException
import com.thoughts.app.domain.embedding.TextEmbedder
import com.thoughts.app.domain.model.Chunk
import com.thoughts.app.domain.model.Embedding
import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.repository.ChunkRepository
import com.thoughts.app.domain.repository.EmbeddingRepository
import com.thoughts.app.domain.repository.IndexManifestRepository
import com.thoughts.app.domain.repository.NoteRepository
import kotlinx.coroutines.CancellationException

/** What one embedding pass did. */
enum class EmbedOutcome {
  /** Nothing was read or written: the note is missing, deleted, blank, not chunked, or chunkless. */
  SKIPPED,
  /** Every chunk has a current vector and the note is [IndexState.INDEXED]. */
  INDEXED,
  /** A newer save or chunk set won; nothing was marked indexed. */
  SUPERSEDED,
  /** The pass failed and the note was marked [IndexState.FAILED] while its body was current. */
  FAILED,
}

/**
 * Why a pass failed. WorkManager uses this to choose between `failure` and `retry`: an unusable
 * embedding capability (missing or mismatched pack, native failure, invalid vector) will not improve
 * by running the same work again, while a storage or other transient error might.
 */
enum class EmbedFailure {
  UNAVAILABLE,
  TRANSIENT,
}

data class EmbedResult(
  val outcome: EmbedOutcome,
  val chunkCount: Int = 0,
  val failure: EmbedFailure? = null,
)

/**
 * Embedding stage for one note.
 *
 * The transitions are `CHUNKED | INDEXING | FAILED -> INDEXING -> INDEXED`. `FAILED` is accepted only
 * so a WorkManager retry can make progress; the backlog scan still starts from `CHUNKED`/`INDEXING`
 * so a permanently failing note is not retried forever.
 *
 * Every chunk is embedded in `ordinal` order as a `RETRIEVAL_DOCUMENT` input carrying the note title,
 * and all vectors are collected before anything is written, so a mid-note failure writes nothing.
 * The pass then re-reads the note and its chunks and abandons the write when either changed, upserts
 * the embeddings under the stable family [EMBEDDING_MODEL_ID], records the pinned-version manifest markers, and only then writes `INDEXED` through the
 * body-guarded compare-and-set. `lexicalScorerVersion` is preserved (never invented) and
 * `lastFullIndexAt` stays reserved for a full rebuild.
 *
 * The runner never throws into the scheduler: failures become [EmbedOutcome.FAILED] while the body is
 * current, and cancellation is rethrown so the surrounding scope can stop cleanly.
 */
class EmbedNoteUseCase(
  private val noteRepository: NoteRepository,
  private val chunkRepository: ChunkRepository,
  private val embeddingRepository: EmbeddingRepository,
  private val indexManifestRepository: IndexManifestRepository,
  private val textEmbedder: TextEmbedder,
  private val embeddingModelVersion: String = EMBEDDING_MODEL_ID,
  private val clock: () -> Long = System::currentTimeMillis,
) {

  suspend operator fun invoke(noteId: Long): EmbedResult {
    return try { execute(noteId) }
    catch (cancelled: CancellationException) { throw cancelled }
    catch (_: Exception) { EmbedResult(EmbedOutcome.FAILED, failure = EmbedFailure.TRANSIENT) }
  }
  private suspend fun execute(noteId: Long): EmbedResult {
    val note = noteRepository.get(noteId) ?: return EmbedResult(EmbedOutcome.SKIPPED)
    if (note.deletedAt != null) return EmbedResult(EmbedOutcome.SKIPPED)
    val body = note.bodyMarkdown
    if (body.isBlank()) return EmbedResult(EmbedOutcome.SKIPPED)
    if (note.indexState !in EMBEDDABLE_STATES) return EmbedResult(EmbedOutcome.SKIPPED)

    val chunks = chunkRepository.getForNote(noteId)
    if (chunks.isEmpty()) return EmbedResult(EmbedOutcome.SKIPPED)
    val ordered = chunks.sortedBy(Chunk::ordinal)

    if (noteRepository.setIndexStateIfBodyUnchanged(noteId, body, IndexState.INDEXING) == null) {
      return EmbedResult(EmbedOutcome.SUPERSEDED)
    }

    return try {
      // Vectors stay in memory until the whole note succeeded, so a failure writes nothing.
      val vectors =
        ordered.map { chunk ->
          textEmbedder.embed(
            EmbeddingInput(role = EmbeddingRole.DOCUMENT, title = note.title, text = chunk.text),
          )
        }
      vectors.forEach { vector -> requireValidVector(vector) }

      // The chunk stage may have replaced the chunks, and the user may have saved a new body.
      val current = noteRepository.get(noteId)
      val currentChunks = chunkRepository.getForNote(noteId)
      if (
        current == null ||
          current.deletedAt != null ||
          current.bodyMarkdown != body ||
          !sameChunks(ordered, currentChunks)
      ) {
        return EmbedResult(EmbedOutcome.SUPERSEDED)
      }

      val createdAt = clock()
      ordered.forEachIndexed { index, chunk ->
        embeddingRepository.put(
          Embedding(
            chunkId = chunk.id,
            modelId = EMBEDDING_MODEL_ID,
            dimensions = EMBEDDING_DIMENSIONS,
            vector = vectors[index],
            createdAt = createdAt,
          ),
        )
      }
      recordEmbeddingManifest()
      if (noteRepository.setIndexStateIfBodyUnchanged(noteId, body, IndexState.INDEXED) == null) {
        return EmbedResult(EmbedOutcome.SUPERSEDED)
      }
      EmbedResult(EmbedOutcome.INDEXED, chunkCount = ordered.size)
    } catch (cancellation: CancellationException) {
      // Leaves the note INDEXING so a later scheduled or backlog run can resume it.
      throw cancellation
    } catch (_: EmbeddingUnavailableException) {
      EmbedResult(failed(noteId, body), failure = EmbedFailure.UNAVAILABLE)
    } catch (_: Exception) {
      EmbedResult(failed(noteId, body), failure = EmbedFailure.TRANSIENT)
    }
  }

  private suspend fun failed(noteId: Long, body: String): EmbedOutcome {
    val updated = noteRepository.setIndexStateIfBodyUnchanged(noteId, body, IndexState.FAILED)
    return if (updated != null) EmbedOutcome.FAILED else EmbedOutcome.SUPERSEDED
  }

  private fun requireValidVector(vector: FloatArray) {
    if (vector.size != EMBEDDING_DIMENSIONS || vector.any { !it.isFinite() }) {
      throw EmbeddingUnavailableException(
        "The embedder returned an invalid vector of ${vector.size} values",
      )
    }
  }

  private fun sameChunks(written: List<Chunk>, current: List<Chunk>): Boolean {
    if (written.size != current.size) return false
    val orderedCurrent = current.sortedBy(Chunk::ordinal)
    return written.indices.all { index ->
      written[index].id == orderedCurrent[index].id &&
        written[index].contentHash == orderedCurrent[index].contentHash
    }
  }

  /**
   * Records the markers that make Ask readiness reachable.
   *
   * The manifest `embeddingModelId` is the compiled pin version; vector rows use the stable family
   * [EMBEDDING_MODEL_ID]. `hnswIndexVersion` from [HNSW_INDEX_VERSION],
   * and `lexicalScorerVersion`/`lastFullIndexAt` are preserved. `INDEXED` therefore means chunks and
   * embeddings are current; lexical metadata becomes current when a later lexical pass raises
   * `lexicalScorerVersion` above 0.
   */
  private suspend fun recordEmbeddingManifest() {
    indexManifestRepository.update { existing ->
      IndexManifest(
        embeddingModelId = embeddingModelVersion,
        chunkingVersion =
          existing?.chunkingVersion?.takeIf { it > 0 } ?: NoteChunker.CHUNKER_VERSION,
        lexicalScorerVersion = existing?.lexicalScorerVersion ?: 0,
        hnswIndexVersion = HNSW_INDEX_VERSION,
        lastFullIndexAt = existing?.lastFullIndexAt,
        lastIndexedNoteAt = clock(),
      )
    }
  }

  companion object {
    /** Version of the persisted HNSW index; a rebuild that changes parameters must bump it. */
    const val HNSW_INDEX_VERSION = 1

    private val EMBEDDABLE_STATES =
      setOf(IndexState.CHUNKED, IndexState.INDEXING, IndexState.FAILED)
  }
}
