package com.thoughts.app.ai.retrieval

import com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS
import com.thoughts.app.domain.embedding.EmbeddingInput
import com.thoughts.app.domain.embedding.EmbeddingRole
import com.thoughts.app.domain.embedding.EmbeddingUnavailableException
import com.thoughts.app.domain.embedding.TextEmbedder
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.repository.ChunkRepository
import com.thoughts.app.domain.repository.EmbeddingRepository
import com.thoughts.app.domain.repository.NoteRepository
import com.thoughts.app.domain.retrieval.MAX_RESULT_LIMIT
import com.thoughts.app.domain.retrieval.RetrievedChunk
import com.thoughts.app.domain.retrieval.SemanticRetriever
import com.thoughts.app.domain.retrieval.SemanticSearchResult
import com.thoughts.app.domain.retrieval.candidateBudget
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Semantic retrieval over the persisted ObjectBox HNSW index.
 *
 * One search embeds the question in `QUERY` format, asks storage for `min(limit * 4, 50)` neighbours
 * of the compiled vector family, maps them back with one chunks query and one notes query, and keeps
 * only chunks whose note is live and [IndexState.INDEXED]. It never scores or scans the whole
 * embedding table: the candidate budget is the only bound that grows with [limit].
 *
 * Retrieval does not read [com.thoughts.app.domain.model.IndexManifest]; Ask readiness already gates
 * on it, and an empty index is a normal empty result (still embedding the question once).
 *
 * Failures are not swallowed. [EmbeddingUnavailableException] from the embedder or from an invalid
 * query vector propagates unchanged, as does [kotlinx.coroutines.CancellationException]. Note text
 * and question text are never logged.
 */
@Singleton
class EmbeddingSemanticRetriever @Inject constructor(
  private val textEmbedder: TextEmbedder,
  private val embeddingRepository: EmbeddingRepository,
  private val chunkRepository: ChunkRepository,
  private val noteRepository: NoteRepository,
) : SemanticRetriever {

  override suspend fun search(question: String, limit: Int): SemanticSearchResult {
    require(limit in 1..MAX_RESULT_LIMIT) {
      "limit must be between 1 and $MAX_RESULT_LIMIT, was $limit"
    }
    val budget = candidateBudget(limit)

    val queryVector =
      textEmbedder.embed(
        EmbeddingInput(role = EmbeddingRole.QUERY, title = null, text = question),
      )
    requireValidQueryVector(queryVector)

    val neighbors = embeddingRepository.nearestNeighbors(queryVector, budget)
    if (neighbors.isEmpty()) {
      return SemanticSearchResult(
        hits = emptyList(),
        examinedCandidates = 0,
        candidateLimitReached = false,
      )
    }

    val chunkIds = neighbors.map { neighbor -> neighbor.chunkId }.distinct()
    val chunksById = chunkRepository.getByIds(chunkIds).associateBy { chunk -> chunk.id }
    val noteIds = chunkIds.mapNotNull { chunkId -> chunksById[chunkId]?.noteId }.distinct()
    val notesById = noteRepository.getByIds(noteIds).associateBy { note -> note.id }

    val hits =
      neighbors
        // Storage already orders by distance, but sorting here keeps the contract explicit and
        // deterministic for any future repository implementation.
        .sortedWith(compareBy({ neighbor -> neighbor.distance }, { neighbor -> neighbor.chunkId }))
        .mapNotNull { neighbor ->
          val chunk = chunksById[neighbor.chunkId] ?: return@mapNotNull null
          val note = notesById[chunk.noteId] ?: return@mapNotNull null
          if (note.deletedAt != null || note.indexState != IndexState.INDEXED) {
            return@mapNotNull null
          }
          RetrievedChunk(
            chunkId = chunk.id,
            noteId = note.id,
            noteTitle = note.title,
            ordinal = chunk.ordinal,
            text = chunk.text,
            startOffset = chunk.startOffset,
            endOffset = chunk.endOffset,
            distance = neighbor.distance,
          )
        }
        .distinctBy { hit -> hit.chunkId }
        .take(limit)

    return SemanticSearchResult(
      hits = hits,
      examinedCandidates = neighbors.size,
      candidateLimitReached = neighbors.size == budget,
    )
  }

  /**
   * Defense in depth: the production adapter already guarantees 768 finite floats, but a fake or
   * future adapter must not be able to reach ObjectBox with a malformed vector.
   */
  private fun requireValidQueryVector(vector: FloatArray) {
    if (vector.size != EMBEDDING_DIMENSIONS || vector.any { value -> !value.isFinite() }) {
      throw EmbeddingUnavailableException(
        "The embedder returned an invalid query vector of ${vector.size} values",
      )
    }
  }
}
