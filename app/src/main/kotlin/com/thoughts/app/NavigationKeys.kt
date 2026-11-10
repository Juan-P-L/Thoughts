package com.thoughts.app

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Navigation destinations for the app shell.
 *
 * The three top-level destinations own a back stack each and are the only destinations shown in
 * the bottom navigation bar. Nested destinations are pushed on the back stack of the top-level
 * destination that started them.
 */
@Serializable data object Notes : NavKey

@Serializable data object Transform : NavKey

@Serializable data object AskAi : NavKey

@Serializable data object Settings : NavKey

/**
 * AI setup/readiness surface. Pushed on the back stack of whichever top-level destination opened it
 * (Settings, the Transform gate, or the Ask AI gate); it is never a bottom-bar destination.
 */
@Serializable data object AiSetup : NavKey

/** Opens the editor for one note. The id is stable across process death. */
@Serializable data class NoteEditor(val noteId: Long) : NavKey

/**
 * Transform prompt handoff. [sourceNoteIds] and [presetId] are the ephemeral selection and preset
 * chosen on the Transform picker; they are tiny, bundle-safe arguments and start no AI work here.
 */
@Serializable data class TransformPrompt(val sourceNoteIds: List<Long>, val presetId: String) : NavKey
