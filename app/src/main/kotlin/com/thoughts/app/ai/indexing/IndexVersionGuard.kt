package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.repository.IndexManifestRepository
import com.thoughts.app.domain.repository.NoteRepository

/** Must run under stage ownership before any producer can publish replacement global markers. */
class IndexVersionGuard(
  private val notes: NoteRepository,
  private val manifests: IndexManifestRepository,
  private val modelVersion: String,
) {
  suspend fun invalidateOldVersions() {
    val manifest = manifests.get()
    if (manifest?.embeddingModelId == modelVersion &&
      manifest.chunkingVersion == NoteChunker.CHUNKER_VERSION &&
      manifest.hnswIndexVersion == EmbedNoteUseCase.HNSW_INDEX_VERSION) return

    // Persist responsibility on every old indexed row before allowing a stage to publish current
    // markers. If any write fails or the process dies here, old markers remain and the next stage
    // repeats this sweep. Once markers become current, unrepaired rows remain durably STALE.
    for (note in notes.listActive()) {
      if (note.deletedAt == null && note.indexState == IndexState.INDEXED) {
        notes.setIndexStateIfBodyUnchanged(note.id, note.bodyMarkdown, IndexState.STALE)
      }
    }
    if (manifest != null) manifests.update { requireNotNull(it).copy(lastFullIndexAt = null) }
  }
}
