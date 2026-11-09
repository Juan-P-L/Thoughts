package com.thoughts.app.domain.repository

import com.thoughts.app.domain.model.Tag
import kotlinx.coroutines.flow.Flow

/**
 * CRUD surface for [Tag]. Tag names are unique case-insensitively; [getOrCreate] resolves a name to
 * the existing tag instead of creating a second row.
 */
interface TagRepository {
  /** Notifies tag observers after a transactional write performed by a sibling repository. */
  fun notifyExternalWrite() {}

  suspend fun create(tag: Tag): Tag

  suspend fun getOrCreate(name: String, createdAt: Long): Tag

  suspend fun get(id: Long): Tag?

  suspend fun findByName(name: String): Tag?

  suspend fun listAll(): List<Tag>

  /**
   * Emits every tag ordered by normalized name. The first emission happens as soon as collection
   * starts, then after every successful [create], [update] and [delete].
   */
  fun observeAll(): Flow<List<Tag>>

  /** Renames the tag. Throws [TagNameConflictException] on a case-insensitive collision. */
  suspend fun update(tag: Tag): Tag

  /** Removes the tag and its note links; notes are kept. */
  suspend fun delete(id: Long): Boolean
}
