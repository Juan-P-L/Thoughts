package com.thoughts.app.ai.retrieval

import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.repository.IndexManifestRepository
import com.thoughts.app.domain.repository.LexicalCorpusRepository
import com.thoughts.app.domain.retrieval.LEXICAL_SCORER_VERSION
import com.thoughts.app.domain.retrieval.LexicalRetriever
import com.thoughts.app.domain.retrieval.LexicalSearchResult
import com.thoughts.app.domain.retrieval.MAX_RESULT_LIMIT
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

class ChunkLexicalRetriever(
  private val corpus: LexicalCorpusRepository,
  private val manifests: IndexManifestRepository,
  private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
  private val tokenizer: LexicalTokenizer = LexicalTokenizer(),
  private val scorer: Bm25LexicalScorer = Bm25LexicalScorer(tokenizer),
) : LexicalRetriever {
  override suspend fun search(question: String, limit: Int): LexicalSearchResult {
    require(limit in 1..MAX_RESULT_LIMIT) { "limit must be in 1..$MAX_RESULT_LIMIT" }
    return withContext(dispatcher) {
      val context = currentCoroutineContext()
      val checkActive = { context.ensureActive() }
      val tokens = tokenizer.tokenize(question, checkActive)
      if (tokens.isEmpty()) return@withContext LexicalSearchResult(emptyList(), 0)
      val documents = corpus.snapshot()
      checkActive()
      val result = scorer.score(tokens, documents, limit, checkActive)
      checkActive()
      if (result.scoredChunkCount > 0) {
        manifests.update { existing ->
          checkActive()
          val current = existing ?: IndexManifest("", 0, 0, 0)
          current.copy(lexicalScorerVersion = maxOf(current.lexicalScorerVersion, LEXICAL_SCORER_VERSION))
        }
      }
      result
    }
  }
}
