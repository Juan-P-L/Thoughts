package com.thoughts.app.domain.index

/** Serializes index stages with replacement imports, without exposing the storage implementation. */
interface IndexMutationGate {
  suspend fun <T> run(block: suspend () -> T): T
}
