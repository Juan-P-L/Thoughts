package com.thoughts.app.data

import com.thoughts.app.data.objectbox.entity.IndexManifestEntity
import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.data.repository.IndexManifestRepositoryImpl
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IndexManifestRepositoryTest : ObjectBoxTestBase() {

  @Test
  fun concurrentFieldTransformsAcrossRepositoryInstancesPreserveEveryMarker() = runTest {
    val initial = IndexManifest("", 0, 0, 0, lastFullIndexAt = 77)
    indexManifestRepository().upsert(initial)
    val start = CountDownLatch(1)
    val executor = Executors.newFixedThreadPool(3)
    try {
      val transforms: List<(IndexManifest?) -> IndexManifest> = listOf(
        { it!!.copy(chunkingVersion = 4, lastIndexedNoteAt = 99) },
        { it!!.copy(embeddingModelId = "version", hnswIndexVersion = 3) },
        { it!!.copy(lexicalScorerVersion = 1) },
      )
      val tasks = transforms.map { transform ->
        executor.submit {
          check(start.await(5, TimeUnit.SECONDS))
          runBlocking { IndexManifestRepositoryImpl(store, Dispatchers.IO).update(transform) }
        }
      }
      start.countDown()
      tasks.forEach { it.get(5, TimeUnit.SECONDS) }
      val expected = IndexManifest("version", 4, 1, 3, 77, 99)
      assertEquals(expected, indexManifestRepository().get())
      assertEquals(1, store.boxFor(IndexManifestEntity::class.java).count())
      reopenStore()
      assertEquals(expected, indexManifestRepository().get())
    } finally { executor.shutdownNow() }
  }

  @Test
  @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
  fun updateCreatesOneRowObservesCommittedChangesAndSkipsEqualValues() = runTest {
    val repository = indexManifestRepository()
    val observed = mutableListOf<IndexManifest?>()
    backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { repository.observe().toList(observed) }
    val first = IndexManifest("", 0, 1, 0)
    repository.update { assertNull(it); first }
    repository.update { it!! }
    repository.update { it!!.copy(chunkingVersion = 2) }
    assertEquals(listOf(null, first, first.copy(chunkingVersion = 2)), observed)
    assertEquals(1, store.boxFor(IndexManifestEntity::class.java).count())
  }

  @Test
  fun failedTransformRollsBackAndEmitsNothing() = runTest {
    val repository = indexManifestRepository()
    val initial = IndexManifest("old", 1, 0, 2)
    repository.upsert(initial)
    val failure = IllegalStateException("failed transform")
    val thrown = runCatching { repository.update { throw failure } }.exceptionOrNull()
    org.junit.Assert.assertSame(failure, thrown)
    assertEquals(initial, repository.get())
  }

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
