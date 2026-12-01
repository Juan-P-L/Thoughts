package com.thoughts.app.acceptance
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import io.objectbox.BoxStore
/** Debug-only access for owned-row cleanup and final acceptance snapshots. */
@EntryPoint @InstallIn(SingletonComponent::class)
interface AcceptanceEntryPoint { fun boxStore(): BoxStore }