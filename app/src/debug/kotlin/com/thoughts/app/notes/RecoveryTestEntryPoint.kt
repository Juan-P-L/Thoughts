package com.thoughts.app.notes

import com.thoughts.app.domain.index.IndexRecovery
import com.thoughts.app.domain.repository.ChunkRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

@EntryPoint
@InstallIn(SingletonComponent::class)
interface RecoveryTestEntryPoint {
  fun indexRecovery(): IndexRecovery
  fun chunkRepository(): ChunkRepository
}
