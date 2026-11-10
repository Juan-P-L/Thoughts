package com.thoughts.app.data.repository

import com.thoughts.app.data.di.IoDispatcher
import com.thoughts.app.data.objectbox.entity.AiJobEntity
import com.thoughts.app.data.objectbox.entity.AiJobEntity_
import com.thoughts.app.data.objectbox.entity.AiResultEntity
import com.thoughts.app.data.objectbox.entity.AiResultEntity_
import com.thoughts.app.data.objectbox.entity.AiSourceEntity
import com.thoughts.app.data.objectbox.entity.AiSourceEntity_
import com.thoughts.app.data.objectbox.mapper.toDomain
import com.thoughts.app.data.objectbox.mapper.toEntity
import com.thoughts.app.domain.model.AiJob
import com.thoughts.app.domain.model.AiJobState
import com.thoughts.app.domain.model.AiResult
import com.thoughts.app.domain.model.AiSource
import com.thoughts.app.domain.repository.AiRepository
import io.objectbox.Box
import io.objectbox.BoxStore
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher

class AiRepositoryImpl @Inject constructor(
  store: BoxStore,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : ObjectBoxRepository(store, dispatcher), AiRepository {

  private val jobs: Box<AiJobEntity> = store.boxFor(AiJobEntity::class.java)
  private val results: Box<AiResultEntity> = store.boxFor(AiResultEntity::class.java)
  private val sources: Box<AiSourceEntity> = store.boxFor(AiSourceEntity::class.java)

  override suspend fun createJob(job: AiJob): AiJob = read {
    val entity = job.copy(id = 0).toEntity()
    entity.id = jobs.put(entity)
    entity.toDomain()
  }

  override suspend fun updateJob(job: AiJob): AiJob = read {
    require(job.id != 0L) { "Cannot update an AI job without an id" }
    check(jobs.get(job.id) != null) { "AI job ${job.id} does not exist" }
    jobs.put(job.toEntity())
    job
  }

  override suspend fun getJob(id: Long): AiJob? = read { jobs.get(id)?.toDomain() }

  override suspend fun createResult(result: AiResult): AiResult = read {
    val entity = result.copy(id = 0).toEntity()
    entity.id = results.put(entity)
    entity.toDomain()
  }

  override suspend fun updateResult(result: AiResult): AiResult = read {
    require(result.id != 0L) { "Cannot update an AI result without an id" }
    check(results.get(result.id) != null) { "AI result ${result.id} does not exist" }
    results.put(result.toEntity())
    result
  }

  override suspend fun getResult(id: Long): AiResult? = read { results.get(id)?.toDomain() }

  override suspend fun resultForJob(jobId: Long): AiResult? = read {
    results.query(AiResultEntity_.jobId.equal(jobId)).build().use { it.findFirst() }?.toDomain()
  }

  override suspend fun addSource(source: AiSource): AiSource = read {
    val entity = source.copy(id = 0).toEntity()
    entity.id = sources.put(entity)
    entity.toDomain()
  }

  override suspend fun sourcesForResult(resultId: Long): List<AiSource> = read {
    sources.query(AiSourceEntity_.resultId.equal(resultId))
      .order(AiSourceEntity_.rank)
      .build()
      .use { query -> query.find().map(AiSourceEntity::toDomain) }
  }

  override suspend fun failIncompleteJobs(atMillis: Long, error: String): Int = transaction {
    val incomplete = AiJobState.values().filterNot { it.isTerminal }
    val rows =
      jobs.query(AiJobEntity_.state.oneOf(incomplete.map { it.name }.toTypedArray()))
        .build()
        .use { query -> query.find() }
    var changed = 0
    for (row in rows) {
      if (row.createdAt > atMillis) continue
      row.state = AiJobState.FAILED.name
      row.error = error
      jobs.put(row)
      changed++
    }
    changed
  }
}

private val AiJobState.isTerminal: Boolean
  get() = this == AiJobState.COMPLETED || this == AiJobState.CANCELLED || this == AiJobState.FAILED
