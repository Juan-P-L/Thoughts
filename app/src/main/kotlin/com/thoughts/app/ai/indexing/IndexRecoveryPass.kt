package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS
import com.thoughts.app.domain.embedding.EMBEDDING_MODEL_ID
import com.thoughts.app.domain.index.LibraryReindexer
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.repository.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Finite snapshot: at most one attempt per note per trigger, with no self-observation retry loop. */
class IndexRecoveryPass(
  private val notes: NoteRepository,
  private val chunks: ChunkRepository,
  private val embeddings: EmbeddingRepository,
  private val manifests: IndexManifestRepository,
  private val stages: IndexStageRunner,
  private val chunker: NoteChunker,
  private val modelVersion: String,
  private val verifyPacks: suspend () -> Unit,
  private val available: suspend () -> Boolean,
  private val chunk: suspend (Long) -> IndexResult,
  private val embed: suspend (Long) -> EmbedResult,
  private val checkpoint: ReindexCheckpoint,
  private val full: LibraryReindexer,
) {
  suspend fun run() {
    verifyPacks()
    if (checkpoint.pending()) {
      full.start()
      return
    }
    val snapshot = stages.run {
      IndexVersionGuard(notes, manifests, modelVersion).invalidateOldVersions()
      notes.listActive().sortedBy { it.id }
    }
    for (expected in snapshot) {
      currentCoroutineContext().ensureActive()
      try {
        stages.run {
          val note = notes.get(expected.id) ?: return@run
          if (note.deletedAt != null || note.bodyMarkdown != expected.bodyMarkdown ||
            note.title != expected.title || note.updatedAt != expected.updatedAt) return@run
          if (note.bodyMarkdown.isBlank()) {
            if (chunks.getForNote(note.id).isNotEmpty()) chunk(note.id)
            return@run
          }
          val manifest = manifests.get()
          val versionsCurrent = manifest?.embeddingModelId == modelVersion &&
            manifest.chunkingVersion == NoteChunker.CHUNKER_VERSION &&
            manifest.hnswIndexVersion == EmbedNoteUseCase.HNSW_INDEX_VERSION
          val actual = chunks.getForNote(note.id).sortedBy { it.ordinal }
          val desired = chunker.chunk(note.id, note.bodyMarkdown)
          val chunksCurrent = actual.size == desired.size && actual.indices.all { i ->
            actual[i].copy(id = 0) == desired[i]
          }
          val vectorsCurrent = chunksCurrent && actual.all { row ->
            val vector = embeddings.getByChunkAndModel(row.id, EMBEDDING_MODEL_ID)
            vector != null && vector.dimensions == EMBEDDING_DIMENSIONS &&
              vector.vector.size == EMBEDDING_DIMENSIONS && vector.vector.all { it.isFinite() }
          }
          if (note.indexState == IndexState.INDEXED && versionsCurrent && vectorsCurrent) return@run
          // Invalidate the global current-version claim until a real successful stage replaces it.
          if (!versionsCurrent || !vectorsCurrent) manifests.update { old ->
            (old ?: com.thoughts.app.domain.model.IndexManifest("", 0, 0, 0)).copy(embeddingModelId = "", hnswIndexVersion = 0, lastFullIndexAt = null)
          }
          if (chunk(note.id).outcome == IndexOutcome.CHUNKED && available()) {
            val current = notes.get(note.id)
            if (current?.title == note.title && current.updatedAt == note.updatedAt) {
              embed(note.id)
              val after = notes.get(note.id)
              if (after != null && (after.title != note.title || after.updatedAt != note.updatedAt))
                notes.setIndexStateIfBodyUnchanged(after.id, after.bodyMarkdown, IndexState.STALE)
            }
          }
        }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (_: Exception) {
        // Disk may also reject failure-state writes. The next launch or explicit retry owns retry.
      }
    }
  }
}
