package com.thoughts.app.data

import com.thoughts.app.data.objectbox.entity.IndexManifestEntity
import com.thoughts.app.domain.model.IndexManifest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IndexManifestRepositoryTest : ObjectBoxTestBase() {

  @Test
  fun upsertReusesTheSingleManifestRow() = runTest {
    val repository = indexManifestRepository()
    assertNull(repository.get())

    val first = IndexManifest(
      embeddingModelId = "embeddinggemma-300m",
      chunkingVersion = 1,
      lexicalScorerVersion = 1,
      hnswIndexVersion = 1,
      lastFullIndexAt = 1_000,
      lastIndexedNoteAt = 1_000,
    )
    repository.upsert(first)

    val second = first.copy(
      chunkingVersion = 2,
      lastFullIndexAt = 2_000,
      lastIndexedNoteAt = 2_500,
    )
    repository.upsert(second)

    reopenStore()

    assertEquals(second, indexManifestRepository().get())
    assertEquals(1, store.boxFor(IndexManifestEntity::class.java).count())
  }

  @Test
  fun observeEmitsTheInitialNullThenTheManifestAfterEachUpsert() = runTest {
    val repository = indexManifestRepository()
    assertNull(repository.observe().first())

    val first = IndexManifest(
      embeddingModelId = "embeddinggemma-300m",
      chunkingVersion = 1,
      lexicalScorerVersion = 1,
      hnswIndexVersion = 1,
    )
    repository.upsert(first)
    assertEquals(first, repository.observe().first())

    val second = first.copy(chunkingVersion = 2, hnswIndexVersion = 2)
    repository.upsert(second)
    assertEquals(second, repository.observe().first())
  }
}
