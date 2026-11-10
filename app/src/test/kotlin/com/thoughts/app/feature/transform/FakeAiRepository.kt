package com.thoughts.app.feature.transform

import com.thoughts.app.domain.model.AiJob
import com.thoughts.app.domain.model.AiResult
import com.thoughts.app.domain.model.AiSource
import com.thoughts.app.domain.repository.AiRepository

/** In-memory [AiRepository] that records job writes and interrupted-job cleanup calls. */
class FakeAiRepository : AiRepository {
  private var nextJobId = 1L
  private var nextResultId = 1L
  private var nextSourceId = 1L

  val jobs: MutableMap<Long, AiJob> = linkedMapOf()
  val createdJobs: MutableList<AiJob> = mutableListOf()
  val updatedJobs: MutableList<AiJob> = mutableListOf()
  val failIncompleteCalls: MutableList<Pair<Long, String>> = mutableListOf()

  var failIncompleteResult: Int = 0
  var nextJobFailure: Throwable? = null

  override suspend fun createJob(job: AiJob): AiJob {
    nextJobFailure?.let { throw it }
    val stored = job.copy(id = nextJobId++)
    jobs[stored.id] = stored
    createdJobs += stored
    return stored
  }

  override suspend fun updateJob(job: AiJob): AiJob {
    jobs[job.id] = job
    updatedJobs += job
    return job
  }

  override suspend fun getJob(id: Long): AiJob? = jobs[id]

  override suspend fun createResult(result: AiResult): AiResult = result.copy(id = nextResultId++)

  override suspend fun updateResult(result: AiResult): AiResult = result

  override suspend fun getResult(id: Long): AiResult? = null

  override suspend fun resultForJob(jobId: Long): AiResult? = null

  override suspend fun addSource(source: AiSource): AiSource = source.copy(id = nextSourceId++)

  override suspend fun sourcesForResult(resultId: Long): List<AiSource> = emptyList()

  override suspend fun failIncompleteJobs(atMillis: Long, error: String): Int {
    failIncompleteCalls += atMillis to error
    return failIncompleteResult
  }
}
