package com.thoughts.app.ai.work

import com.thoughts.app.ai.download.ModelPackFileStore
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.model.matchesInstalled
import com.thoughts.app.domain.repository.ModelPackRepository
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

/** Checks installed metadata and local bytes without constructing or loading a native embedder. */
class EmbeddingPackPreflight @Inject constructor(
  private val packs: ModelPackRepository,
  private val files: ModelPackFileStore,
  private val pins: List<PinnedModelPack>,
) {
  suspend fun isAvailable(): Boolean = try {
    val pin = pins.firstOrNull { it.role == ModelPackRole.EMBEDDING }
    val row = packs.getByRole(ModelPackRole.EMBEDDING)
    if (pin == null || row == null || row.state != ModelPackState.INSTALLED || !pin.matchesInstalled(row)) {
      false
    } else {
      val file = File(files.finalPath(pin.fileName))
      file.isAbsolute && file.isFile && file.length() == pin.sizeBytes
    }
  } catch (cancelled: CancellationException) {
    throw cancelled
  } catch (_: Exception) {
    false
  }
}
