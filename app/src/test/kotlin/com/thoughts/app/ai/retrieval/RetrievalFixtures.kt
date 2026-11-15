package com.thoughts.app.ai.retrieval

import com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS
import com.thoughts.app.domain.embedding.EmbeddingInput
import com.thoughts.app.domain.embedding.TextEmbedder
import com.thoughts.app.domain.model.Chunk
import com.thoughts.app.domain.model.Embedding
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.repository.ChunkRepository
import com.thoughts.app.domain.repository.EmbeddingRepository
import com.thoughts.app.domain.repository.NoteRepository
import com.thoughts.app.domain.retrieval.EmbeddingNeighbor
import kotlin.math.sqrt

/** Deterministic pseudo-random 768-float vector in `[-1, 1)` from a 64-bit LCG. */
fun seededVector(seed: Long, dimensions: Int = EMBEDDING_DIMENSIONS): FloatArray {
  var state = seed
  return FloatArray(dimensions) {
    state = state * 6364136223846793005L + 1442695040888963407L
    val bits = ((state ushr 40) and 0xFFFFFF).toInt()
    (bits / 8_388_608.0 - 1.0).toFloat()
  }
}

/** `1 - cos(left, right)`, the same ordering ObjectBox's COSINE index uses. */
fun cosineDistance(left: FloatArray, right: FloatArray): Double {
  var dot = 0.0
  var leftNorm = 0.0
  var rightNorm = 0.0
  for (index in left.indices) {
    dot += left[index].toDouble() * right[index].toDouble()
    leftNorm += left[index].toDouble() * left[index].toDouble()
    rightNorm += right[index].toDouble() * right[index].toDouble()
  }
  val denominator = sqrt(leftNorm) * sqrt(rightNorm)
  return if (denominator == 0.0) 1.0 else 1.0 - dot / denominator
}

/** Records every embed call, then returns the configured vector or throws the configured failure. */
class RecordingTextEmbedder(
  private val vector: FloatArray = FloatArray(EMBEDDING_DIMENSIONS) { 1f },
  private val failure: Throwable? = null,
) : TextEmbedder {
  val inputs = mutableListOf<EmbeddingInput>()

  override suspend fun embed(input: EmbeddingInput): FloatArray {
    inputs.add(input)
    failure?.let { throw it }
    return vector
  }
}

/** Fixed neighbour result that records `(queryVector, maxResults)` for every storage query. */
class FixedNeighborEmbeddingRepository(
  private val neighbors: List<EmbeddingNeighbor> = emptyList(),
) : EmbeddingRepository {
  val requests = mutableListOf<NeighborRequest>()

  override suspend fun nearestNeighbors(
    queryVector: FloatArray,
    maxResults: Int,
  ): List<EmbeddingNeighbor> {
    requests.add(NeighborRequest(queryVector.copyOf(), maxResults))
    return neighbors.take(maxResults)
  }

  override suspend fun put(embedding: Embedding): Embedding = unsupported()

  override suspend fun getByChunkAndModel(chunkId: Long, modelId: String): Embedding? = unsupported()

  override suspend fun deleteForChunk(chunkId: Long) = unsupported()

  override suspend fun deleteForModel(modelId: String) = unsupported()

  data class NeighborRequest(val queryVector: FloatArray, val maxResults: Int)

  private fun unsupported(): Nothing =
    throw UnsupportedOperationException("Retrieval must not write embeddings")
}

/** In-memory chunk lookup that records each requested id set. */
class MapChunkRepository(private val chunks: List<Chunk> = emptyList()) : ChunkRepository {
  val idRequests = mutableListOf<List<Long>>()

  override suspend fun getByIds(ids: List<Long>): List<Chunk> {
    idRequests.add(ids)
    if (ids.isEmpty()) return emptyList()
    val wanted = ids.toSet()
    return chunks.filter { it.id in wanted }
  }

  override suspend fun replaceForNote(noteId: Long, chunks: List<Chunk>): List<Chunk> = unsupported()

  override suspend fun getForNote(noteId: Long): List<Chunk> = unsupported()

  override suspend fun deleteForNote(noteId: Long) = unsupported()

  private fun unsupported(): Nothing =
    throw UnsupportedOperationException("Retrieval must not write chunks")
}

/** In-memory note lookup that records each requested id set. */
class MapNoteRepository(private val notes: List<Note> = emptyList()) : NoteRepository {
  val idRequests = mutableListOf<List<Long>>()

  override suspend fun getByIds(ids: List<Long>): List<Note> {
    idRequests.add(ids)
    if (ids.isEmpty()) return emptyList()
    val wanted = ids.toSet()
    return notes.filter { it.id in wanted }
  }

  override suspend fun create(note: Note): Note = unsupported()

  override suspend fun update(note: Note): Note = unsupported()

  override suspend fun get(id: Long): Note? = notes.firstOrNull { it.id == id }

  override suspend fun setIndexStateIfBodyUnchanged(
    id: Long,
    expectedBodyMarkdown: String,
    indexState: IndexState,
  ): Note? = unsupported()

  override suspend fun listActive(): List<Note> = unsupported()

  override fun observeActive(): kotlinx.coroutines.flow.Flow<List<Note>> = unsupported()

  override suspend fun softDelete(id: Long, deletedAt: Long): Boolean = unsupported()

  override suspend fun restore(id: Long): Boolean = unsupported()

  override suspend fun purge(id: Long): Boolean = unsupported()

  override suspend fun purgeDeletedBefore(cutoffMillis: Long): Int = unsupported()

  private fun unsupported(): Nothing =
    throw UnsupportedOperationException("Retrieval must not write notes")
}

/** Builds a note fixture with an explicit id and index state. */
fun retrievalNote(
  id: Long,
  title: String = "Note $id",
  indexState: IndexState = IndexState.INDEXED,
  deletedAt: Long? = null,
): Note =
  Note(
    id = id,
    title = title,
    bodyMarkdown = "body of $title",
    origin = NoteOrigin.USER,
    createdAt = 1_000,
    updatedAt = 1_000,
    deletedAt = deletedAt,
    indexState = indexState,
  )

/** Builds a chunk fixture with an explicit id. */
fun retrievalChunk(
  id: Long,
  noteId: Long,
  ordinal: Int = 0,
  text: String = "chunk $id",
): Chunk =
  Chunk(
    id = id,
    noteId = noteId,
    ordinal = ordinal,
    text = text,
    startOffset = ordinal * 100,
    endOffset = ordinal * 100 + text.length,
    contentHash = "hash-$id",
    indexVersion = 1,
  )
