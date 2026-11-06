package com.thoughts.app.data

import com.thoughts.app.data.objectbox.entity.MyObjectBox
import com.thoughts.app.data.repository.AiRepositoryImpl
import com.thoughts.app.data.repository.ChunkRepositoryImpl
import com.thoughts.app.data.repository.EmbeddingRepositoryImpl
import com.thoughts.app.data.repository.IndexManifestRepositoryImpl
import com.thoughts.app.data.repository.ModelPackRepositoryImpl
import com.thoughts.app.data.repository.NoteRepositoryImpl
import com.thoughts.app.data.repository.NoteTagRepositoryImpl
import com.thoughts.app.data.repository.TagRepositoryImpl
import com.thoughts.app.domain.model.Chunk
import com.thoughts.app.domain.model.Embedding
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.model.Tag
import io.objectbox.BoxStore
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Before

/**
 * Opens a real ObjectBox store in a temporary directory, without an emulator.
 *
 * Android local unit tests use the desktop native library that the ObjectBox Gradle plugin adds to
 * `testImplementation`; the production store is opened lazily by Hilt and is never touched here.
 */
abstract class ObjectBoxTestBase {
  protected lateinit var store: BoxStore
  protected val dispatcher: CoroutineDispatcher = Dispatchers.Unconfined

  private lateinit var directory: File

  @Before
  fun setUpObjectBox() {
    directory = Files.createTempDirectory("thoughts-objectbox-test").toFile()
    store = openStore()
  }

  @After
  fun tearDownObjectBox() {
    if (::store.isInitialized) {
      store.close()
    }
    BoxStore.deleteAllFiles(directory)
    directory.deleteRecursively()
  }

  /** Closes the store and reopens it against the same directory, so rows are read from disk. */
  protected fun reopenStore() {
    store.close()
    store = openStore()
  }

  protected fun noteRepository() = NoteRepositoryImpl(store, dispatcher)

  protected fun tagRepository() = TagRepositoryImpl(store, dispatcher)

  protected fun noteTagRepository() = NoteTagRepositoryImpl(store, dispatcher)

  protected fun chunkRepository() = ChunkRepositoryImpl(store, dispatcher)

  protected fun embeddingRepository() = EmbeddingRepositoryImpl(store, dispatcher)

  protected fun aiRepository() = AiRepositoryImpl(store, dispatcher)

  protected fun modelPackRepository() = ModelPackRepositoryImpl(store, dispatcher)

  protected fun indexManifestRepository() = IndexManifestRepositoryImpl(store, dispatcher)

  protected fun note(
    title: String = "A note",
    bodyMarkdown: String = "Some body",
    createdAt: Long = 1_000,
    updatedAt: Long = 1_000,
    indexState: IndexState = IndexState.NOT_INDEXED,
  ): Note = Note(
    title = title,
    bodyMarkdown = bodyMarkdown,
    origin = NoteOrigin.USER,
    createdAt = createdAt,
    updatedAt = updatedAt,
    indexState = indexState,
  )

  protected fun tag(name: String = "Work", createdAt: Long = 1_000): Tag =
    Tag(name = name, createdAt = createdAt)

  protected fun chunk(noteId: Long, ordinal: Int = 0, text: String = "chunk text"): Chunk = Chunk(
    noteId = noteId,
    ordinal = ordinal,
    text = text,
    startOffset = ordinal * 10,
    endOffset = ordinal * 10 + text.length,
    contentHash = "hash-$ordinal",
    indexVersion = 1,
  )

  protected fun embedding(
    chunkId: Long,
    dimensions: Int = 768,
    vector: FloatArray = FloatArray(dimensions) { it.toFloat() },
    modelId: String = "embeddinggemma-300m",
  ): Embedding = Embedding(
    chunkId = chunkId,
    modelId = modelId,
    dimensions = dimensions,
    vector = vector,
    createdAt = 2_000,
  )

  private fun openStore(): BoxStore = MyObjectBox.builder().directory(directory).build()
}
