package com.thoughts.app.domain.backup

/**
 * Signals that the selected file is not a supported Thoughts backup. The UI maps this type to the
 * actionable "invalid backup" message, so it lives in the domain boundary instead of the adapter.
 */
class BackupFormatException(message: String, cause: Throwable? = null) : IllegalArgumentException(message, cause)
