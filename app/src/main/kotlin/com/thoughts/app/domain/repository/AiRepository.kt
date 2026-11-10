package com.thoughts.app.domain.repository

import com.thoughts.app.domain.model.AiJob
import com.thoughts.app.domain.model.AiJobState
import com.thoughts.app.domain.model.AiResult
import com.thoughts.app.domain.model.AiSource

/**
 * Storage for AI jobs, results and provenance sources. Provenance rows are independent of note
 * rows: deleting a source note never cascades into AI data.
 */
interface AiRepository {
  suspend fun createJob(job: AiJob): AiJob

  suspend fun updateJob(job: AiJob): AiJob

  suspend fun getJob(id: Long): AiJob?

  suspend fun createResult(result: AiResult): AiResult

  suspend fun updateResult(result: AiResult): AiResult

  suspend fun getResult(id: Long): AiResult?

  suspend fun resultForJob(jobId: Long): AiResult?

  suspend fun addSource(source: AiSource): AiSource

  suspend fun sourcesForResult(resultId: Long): List<AiSource>

  /**
   * Marks every non-terminal job created at or before [atMillis] as [AiJobState.FAILED] with
   * [error] and returns how many rows changed.
   *
   * The app has no background generation: a job that is still `QUEUED`, `RETRIEVING`,
   * `GENERATING` or `STREAMING` when a new prompt session starts was interrupted by a process
   * death and can never be resumed.
   */
  suspend fun failIncompleteJobs(atMillis: Long, error: String): Int
}
