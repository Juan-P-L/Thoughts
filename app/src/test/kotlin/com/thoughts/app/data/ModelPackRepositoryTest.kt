package com.thoughts.app.data

import com.thoughts.app.domain.model.ModelPack
import com.thoughts.app.domain.model.ModelPackFormat
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackRuntime
import com.thoughts.app.domain.model.ModelPackState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelPackRepositoryTest : ObjectBoxTestBase() {

  @Test
  fun upsertKeepsOnePackPerRole() = runTest {
    val repository = modelPackRepository()
    repository.upsert(
      ModelPack(
        role = ModelPackRole.LLM,
        runtime = ModelPackRuntime.LITERT_LM,
        format = ModelPackFormat.LITERTLM,
        version = "1",
        fileName = "gemma3-1b-it-int4.litertlm",
        sizeBytes = 529_000_000,
        sha256 = "llm-sha",
        sourceUrl = "https://example.invalid/gemma",
        license = "Gemma license",
        state = ModelPackState.INSTALLED,
        installedAt = 1_000,
      ),
    )
    repository.upsert(
      ModelPack(
        role = ModelPackRole.EMBEDDING,
        runtime = ModelPackRuntime.MEDIAPIPE_TEXT,
        format = ModelPackFormat.TASK,
        version = "1",
        fileName = "embeddinggemma-300m.task",
        sizeBytes = 179_000_000,
        sha256 = "embedding-sha",
        sourceUrl = "https://example.invalid/embeddinggemma",
        license = "Gemma license",
        state = ModelPackState.INSTALLED,
        installedAt = 1_000,
      ),
    )

    assertEquals(ModelPackRole.LLM, repository.getByRole(ModelPackRole.LLM)?.role)
    assertEquals(ModelPackRole.EMBEDDING, repository.getByRole(ModelPackRole.EMBEDDING)?.role)
    assertEquals(2, repository.listAll().size)

    val replacement = repository.getByRole(ModelPackRole.LLM)!!.copy(version = "2")
    repository.upsert(replacement)

    assertEquals("2", repository.getByRole(ModelPackRole.LLM)?.version)
    assertEquals(2, repository.listAll().size)
  }

  @Test
  fun deleteRemovesOnlyTheRequestedPack() = runTest {
    val repository = modelPackRepository()
    val llm = repository.upsert(pack(ModelPackRole.LLM))
    val embedding = repository.upsert(pack(ModelPackRole.EMBEDDING))

    assertTrue(repository.delete(embedding.id))

    assertNotNull(repository.getByRole(ModelPackRole.LLM))
    assertEquals(listOf(llm.id), repository.listAll().map { it.id })
    assertEquals(1, repository.listAll().size)
  }

  @Test
  fun observeAllEmitsCurrentRowsImmediatelyAndAfterWrites() = runTest {
    val repository = modelPackRepository()

    assertEquals(emptyList<Long>(), repository.observeAll().first().map { it.id })

    val llm = repository.upsert(pack(ModelPackRole.LLM))
    assertEquals(listOf(llm.id), repository.observeAll().first().map { it.id })

    val embedding = repository.upsert(pack(ModelPackRole.EMBEDDING))
    assertEquals(
      setOf(llm.id, embedding.id),
      repository.observeAll().first().map { it.id }.toSet(),
    )

    assertTrue(repository.delete(llm.id))
    assertEquals(listOf(embedding.id), repository.observeAll().first().map { it.id })
  }

  private fun pack(role: ModelPackRole): ModelPack = ModelPack(
    role = role,
    runtime = if (role == ModelPackRole.LLM) {
      ModelPackRuntime.LITERT_LM
    } else {
      ModelPackRuntime.MEDIAPIPE_TEXT
    },
    format = if (role == ModelPackRole.LLM) ModelPackFormat.LITERTLM else ModelPackFormat.TASK,
    version = "1",
    fileName = "$role.bin",
    sizeBytes = 1,
    sha256 = "$role-sha",
    sourceUrl = "https://example.invalid/$role",
    license = "test",
    state = ModelPackState.ABSENT,
  )
}
