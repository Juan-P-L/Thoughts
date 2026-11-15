package com.thoughts.app.ai

import com.thoughts.app.ai.indexing.EmbedNoteUseCase
import com.thoughts.app.ai.indexing.EmbedOutcome
import com.thoughts.app.domain.model.Chunk
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.repository.ChunkRepository
import com.thoughts.app.domain.repository.NoteRepository

/**
 * The agreed small bilingual fixture for the opt-in retrieval gate.
 *
 * Six one-chunk notes keep a top-3 result discriminating for each language: two launch-plan notes
 * (one English, one Spanish), two soup recipes (one per language), and unrelated tax and travel
 * notes as distractors. Texts are short so on-device embedding stays cheap.
 */
data class RetrievalFixtureNote(val title: String, val body: String)

/** One agreed question and the fixture note it must retrieve. */
data class RetrievalFixtureQuestion(
  val language: String,
  val question: String,
  val expectedTitle: String,
)

val retrievalFixtureNotes =
  listOf(
    RetrievalFixtureNote(
      title = "Launch plan",
      body = "The launch review is on Friday and needs two demos.",
    ),
    RetrievalFixtureNote(
      title = "Plan de lanzamiento",
      body = "La revisión del lanzamiento es el viernes y necesita dos demostraciones.",
    ),
    RetrievalFixtureNote(
      title = "Soup recipe",
      body = "Simmer the vegetable soup on low heat for twenty minutes.",
    ),
    RetrievalFixtureNote(
      title = "Receta de sopa",
      body = "Cocina la sopa de verduras a fuego lento durante veinte minutos.",
    ),
    RetrievalFixtureNote(
      title = "Tax notes",
      body = "Las deducciones fiscales se presentan antes del 30 de junio.",
    ),
    RetrievalFixtureNote(
      title = "Travel packing",
      body = "Pack a rain jacket, hiking boots and a water bottle for the trip.",
    ),
  )

val retrievalFixtureQuestions =
  listOf(
    RetrievalFixtureQuestion(
      language = "en",
      question = "When is the launch review?",
      expectedTitle = "Launch plan",
    ),
    RetrievalFixtureQuestion(
      language = "es",
      question = "¿Cuándo es la revisión del lanzamiento?",
      expectedTitle = "Plan de lanzamiento",
    ),
  )

/** A fixture note after it was chunked and embedded, kept only in memory. */
data class SeededRetrievalSource(val noteId: Long, val chunkId: Long, val title: String)

/**
 * Writes every fixture note as `CHUNKED` with one chunk and embeds it through the production
 * [EmbedNoteUseCase], so the rows under test are exactly what the app's pipeline writes.
 */
suspend fun seedRetrievalFixture(
  notes: NoteRepository,
  chunks: ChunkRepository,
  embedNote: EmbedNoteUseCase,
): List<SeededRetrievalSource> =
  retrievalFixtureNotes.map { fixture ->
    val note =
      notes.create(
        Note(
          title = fixture.title,
          bodyMarkdown = fixture.body,
          origin = NoteOrigin.USER,
          createdAt = FIXTURE_TIMESTAMP,
          updatedAt = FIXTURE_TIMESTAMP,
          indexState = IndexState.CHUNKED,
        ),
      )
    val written =
      chunks
        .replaceForNote(
          note.id,
          listOf(
            Chunk(
              noteId = note.id,
              ordinal = 0,
              text = fixture.body,
              startOffset = 0,
              endOffset = fixture.body.length,
              contentHash = "fixture-hash",
              indexVersion = 1,
            ),
          ),
        )
        .single()
    val result = embedNote(note.id)
    check(result.outcome == EmbedOutcome.INDEXED) {
      "Fixture note '${fixture.title}' was ${result.outcome}, not INDEXED"
    }
    SeededRetrievalSource(noteId = note.id, chunkId = written.id, title = fixture.title)
  }

private const val FIXTURE_TIMESTAMP = 1_700_000_000_000L
