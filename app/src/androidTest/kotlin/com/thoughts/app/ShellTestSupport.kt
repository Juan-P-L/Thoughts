package com.thoughts.app

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithTag

/**
 * The shell composes nothing until the persisted app language resolves, so tests that interact
 * immediately after launch must wait for the bottom bar instead of racing the DataStore read.
 */
fun ComposeTestRule.waitForShell() {
  waitUntil(10_000) {
    onAllNodesWithTag("bottom_nav_notes").fetchSemanticsNodes().isNotEmpty()
  }
}
