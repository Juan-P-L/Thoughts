package com.thoughts.app.qualification

import com.thoughts.app.ai.download.ModelPackDownloader
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/** Debug-only provisioning access; release has no candidate/model-selection interface. */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface QualificationEntryPoint {
  fun downloader(): ModelPackDownloader
  fun mutationGate(): com.thoughts.app.domain.index.IndexMutationGate
}