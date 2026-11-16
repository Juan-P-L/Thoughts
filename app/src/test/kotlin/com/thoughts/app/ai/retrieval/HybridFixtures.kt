package com.thoughts.app.ai.retrieval

import com.thoughts.app.domain.retrieval.LexicalRetriever
import com.thoughts.app.domain.retrieval.LexicalSearchResult
import com.thoughts.app.domain.retrieval.LexicallyScoredChunk
import com.thoughts.app.domain.retrieval.RetrievedChunk
import com.thoughts.app.domain.retrieval.SemanticRetriever
import com.thoughts.app.domain.retrieval.SemanticSearchResult

/**
 * Hybrid-only test builders and retrievers.
 *
 * The accepted semantic/lexical fixtures stay untouched: these helpers only shape the two pools the
 * fusion layer consumes and record how the orchestration calls each retriever.
 */

internal fun semanticHit(
  chunkId: Long,
  noteId: Long = chunkId,
  distance: Double = 0.0,
  noteTitle: String = "Note $noteId",
  ordinal: Int = 0,
  text: String = "text $chunkId",
): RetrievedChunk =
  RetrievedChunk(
    chunkId = chunkId,
    noteId = noteId,
    noteTitle = noteTitle,
    ordinal = ordinal,
    text = text,
    startOffset = ordinal * 100,
    endOffset = ordinal * 100 + text.length,
    distance = distance,
  )

internal fun lexicalHit(
  chunkId: Long,
  noteId: Long = chunkId,
  score: Double = 1.0,
  noteTitle: String = "Note $noteId",
  ordinal: Int = 0,
  text: String = "text $chunkId",
): LexicallyScoredChunk =
  LexicallyScoredChunk(
    chunkId = chunkId,
    noteId = noteId,
    noteTitle = noteTitle,
    ordinal = ordinal,
    text = text,
    startOffset = ordinal * 100,
    endOffset = ordinal * 100 + text.length,
    score = score,
  )

/** Records each `(question, limit)` request and can append to a shared call log. */
internal class RecordingSemanticRetriever(
  var result: SemanticSearchResult = SemanticSearchResult(emptyList(), 0, false),
  private val calls: MutableList<String>? = null,
) : SemanticRetriever {
  val requests = mutableListOf<Pair<String, Int>>()
  var failure: Throwable? = null

  override suspend fun search(question: String, limit: Int): SemanticSearchResult {
    requests.add(question to limit)
    calls?.add("semantic")
    failure?.let { throw it }
    return result
  }
}

/** Records each `(question, limit)` request and can append to a shared call log. */
internal class RecordingLexicalRetriever(
  var result: LexicalSearchResult = LexicalSearchResult(emptyList(), 0),
  private val calls: MutableList<String>? = null,
) : LexicalRetriever {
  val requests = mutableListOf<Pair<String, Int>>()
  var failure: Throwable? = null

  override suspend fun search(question: String, limit: Int): LexicalSearchResult {
    requests.add(question to limit)
    calls?.add("lexical")
    failure?.let { throw it }
    return result
  }
}
