package com.thoughts.app.ai.retrieval

import com.thoughts.app.domain.model.Chunk
import com.thoughts.app.domain.model.CURRENT_CHUNK_VERSION
import com.thoughts.app.domain.repository.LexicalDocument
import java.security.MessageDigest

internal fun lexicalDocument(
  id: Long = 1,
  body: String = "alpha",
  title: String = "",
  noteId: Long = id,
): LexicalDocument = LexicalDocument(
  Chunk(id, noteId, 0, body, 0, body.length, lexicalHash(body), CURRENT_CHUNK_VERSION), title,
)

internal fun lexicalHash(text: String): String = MessageDigest.getInstance("SHA-256")
  .digest(text.toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
