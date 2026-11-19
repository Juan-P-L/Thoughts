package com.thoughts.app.ai

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.toModelPack
import com.thoughts.app.domain.repository.IndexManifestRepository
import com.thoughts.app.domain.repository.ModelPackRepository
import com.thoughts.app.domain.setup.LicenseAcceptanceStore
import com.thoughts.app.feature.ai.AiEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking

/**
 * Instrumented-test access to the same AI setup graph the app uses.
 *
 * The entry point itself is the production `AiEntryPoint`; a Hilt entry point declared only in
 * `androidTest` cannot be cast from the application component.
 */
private fun aiEntryPoint(): AiEntryPoint =
  EntryPointAccessors.fromApplication(
    ApplicationProvider.getApplicationContext<Context>(),
    AiEntryPoint::class.java,
  )

fun aiModelPackRepository(): ModelPackRepository = aiEntryPoint().modelPackRepository()

fun aiIndexManifestRepository(): IndexManifestRepository = aiEntryPoint().indexManifestRepository()

fun aiLicenseAcceptanceStore(): LicenseAcceptanceStore = aiEntryPoint().licenseAcceptanceStore()

/**
 * Resets every AI setup input: deletes all model-pack rows, clears the acceptance record, and resets
 * the single index manifest to its unusable defaults. No download is ever started.
 */
fun clearAiSetup() {
  runBlocking {
    val packs = aiModelPackRepository()
    packs.listAll().forEach { pack -> packs.delete(pack.id) }
    aiLicenseAcceptanceStore().clear()
    aiIndexManifestRepository().upsert(BlankManifest)
  }
}

/** Seeds the exact compiled pins as installed rows, so readiness and the handshake can pass. */
fun seedInstalledModelPacks(indexUsable: Boolean = false) {
  runBlocking {
    val packs = aiModelPackRepository()
    aiEntryPoint().pinnedModelPacks().forEach { pinned ->
      packs.upsert(pinned.toModelPack(state = ModelPackState.INSTALLED, installedAt = NOW))
    }
    aiIndexManifestRepository().upsert(if (indexUsable) UsableManifest else BlankManifest)
  }
}

/** Seeds only the language pack, which is enough for Transform readiness. */
fun seedInstalledLlmPack() {
  runBlocking {
    val pinned =
      aiEntryPoint().pinnedModelPacks().first { pack -> pack.role == ModelPackRole.LLM }
    aiModelPackRepository().upsert(pinned.toModelPack(ModelPackState.INSTALLED, NOW))
  }
}

/** Records the Gemma Terms acceptance without starting a download. */
fun acceptGemmaTerms() {
  runBlocking { aiLicenseAcceptanceStore().accept(NOW) }
}

fun seedUsableIndexManifest() {
  runBlocking { aiIndexManifestRepository().upsert(UsableManifest) }
}

private const val NOW = 1_700_000_000_000L

private val BlankManifest =
  IndexManifest(
    embeddingModelId = "",
    chunkingVersion = 0,
    lexicalScorerVersion = 0,
    hnswIndexVersion = 0,
  )

private val UsableManifest =
  IndexManifest(
    embeddingModelId = "embeddinggemma-300m-task-v1",
    chunkingVersion = 1,
    lexicalScorerVersion = 1,
    hnswIndexVersion = 1,
    lastFullIndexAt = NOW,
    lastIndexedNoteAt = NOW,
  )
