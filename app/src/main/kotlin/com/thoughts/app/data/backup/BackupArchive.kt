package com.thoughts.app.data.backup

import kotlinx.serialization.Serializable

@Serializable
internal data class BackupArchive(
  val schemaVersion: Int,
  val exportedAt: Long,
  val notes: List<BackupNote>,
  val tags: List<BackupTag>,
  val noteTags: List<BackupNoteTag>,
  val aiJobs: List<BackupAiJob>,
  val aiResults: List<BackupAiResult>,
  val aiSources: List<BackupAiSource>,
)

@Serializable
internal data class BackupNote(
  val id: Long, val title: String, val bodyMarkdown: String, val origin: String,
  val createdAt: Long, val updatedAt: Long, val deletedAt: Long?, val aiResultId: Long?,
)

@Serializable internal data class BackupTag(val id: Long, val name: String, val createdAt: Long)
@Serializable internal data class BackupNoteTag(val id: Long, val noteId: Long, val tagId: Long, val createdAt: Long)

@Serializable
internal data class BackupAiJob(
  val id: Long, val action: String, val scope: String, val sourceNoteIds: List<Long>,
  val presetId: String?, val userPrompt: String?, val llmModelVersion: String?,
  val embeddingModelVersion: String?, val promptTemplateVersion: String?, val createdAt: Long,
  val state: String, val error: String?,
)

@Serializable
internal data class BackupAiResult(
  val id: Long, val jobId: Long, val contentMarkdown: String, val createdAt: Long,
  val savedNoteId: Long?, val completedAt: Long?,
)

@Serializable
internal data class BackupAiSource(
  val id: Long, val resultId: Long, val noteId: Long, val rank: Int,
  val excerpt: String, val noteTitleSnapshot: String,
)
