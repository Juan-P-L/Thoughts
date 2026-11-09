package com.thoughts.app.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class BackupPickerResultTest {
  @Test
  fun nullSafResultDoesNotStartBackupOperation() {
    var operationsStarted = 0

    runIfBackupUriSelected<String>(null) { operationsStarted++ }

    assertEquals(0, operationsStarted)
  }

  @Test
  fun selectedSafUriIsPassedToBackupOperation() {
    var selected: String? = null

    runIfBackupUriSelected("content://backup.zip") { selected = it }

    assertEquals("content://backup.zip", selected)
  }
}
