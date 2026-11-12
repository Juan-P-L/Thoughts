package com.thoughts.app.feature.transform

/**
 * Stable Transform preset identifiers, including deferred actions retained for compatibility.
 *
 * [id] is the stable route/AI-job value: `AiJob.presetId` uses the same strings, and later features
 * map `summarize` to `AiAction.SUMMARIZE`, the three middle ids to `AiAction.PRESET`, and
 * `generate_note` to `AiAction.GENERATE`. Only the id is carried across navigation; no prompt
 * template or AI action is created in this slice.
 */
enum class TransformPreset(val id: String) {
  SUMMARIZE("summarize"),
  KEY_INSIGHTS("key_insights"),
  ACTION_ITEMS("action_items"),
  TIMELINE("timeline"),
  GENERATE_NOTE("generate_note"),
  ;

  companion object {
    val DEFAULT = SUMMARIZE

    /** Resolves a route id to its preset, or `null` for an unknown/stale id. */
    fun fromId(id: String): TransformPreset? = entries.firstOrNull { it.id == id }
  }
}
