package com.thoughts.app.ui.settings

import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thoughts.app.R
import com.thoughts.app.domain.backup.BackupFormatException
import com.thoughts.app.domain.settings.AppLanguage
import com.thoughts.app.feature.settings.IndexSettingsViewModel
import com.thoughts.app.feature.ai.AiSetupViewModel
import com.thoughts.app.feature.notes.NotesEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch

@Composable
fun BackupSettingsRoute(
  onBack: () -> Unit,
  aiSetupViewModel: AiSetupViewModel,
  indexViewModel: IndexSettingsViewModel,
  onOpenAiSetup: () -> Unit,
  language: AppLanguage,
  onSelectLanguage: (AppLanguage) -> Unit,
  languageWriteFailed: Boolean = false,
  onRetryLanguage: () -> Unit = {},
) {
  val indexState by indexViewModel.uiState.collectAsStateWithLifecycle()
  val aiState by aiSetupViewModel.uiState.collectAsStateWithLifecycle()
  val context = LocalContext.current
  val repository = remember(context) {
    EntryPointAccessors.fromApplication(context.applicationContext, NotesEntryPoint::class.java)
      .backupRepository()
  }
  val scope = rememberCoroutineScope()
  var busy by remember { mutableStateOf(false) }
  var operationStatus by remember { mutableStateOf<BackupOperationStatus?>(null) }

  val message = when (val status = operationStatus) {
    BackupOperationStatus.Exporting -> stringResource(R.string.backup_exporting)
    BackupOperationStatus.Importing -> stringResource(R.string.backup_importing)
    BackupOperationStatus.Exported -> stringResource(R.string.backup_export_success)
    is BackupOperationStatus.Imported -> stringResource(
      R.string.backup_import_success,
      pluralStringResource(R.plurals.backup_import_notes, status.notes, status.notes),
      pluralStringResource(R.plurals.backup_import_tags, status.tags, status.tags),
    )
    BackupOperationStatus.Invalid -> stringResource(R.string.backup_invalid)
    BackupOperationStatus.IndexBusy -> stringResource(R.string.settings_backup_index_busy)
    BackupOperationStatus.Error -> stringResource(R.string.backup_operation_error)
    null -> null
  }

  fun handle(uri: Uri?, export: Boolean) {
    if (uri == null) { busy = false; return }
    busy = true
    runIfBackupUriSelected(uri, indexViewModel.isRunning(), onBlocked = {
      busy = false
      operationStatus = BackupOperationStatus.IndexBusy
    }) { selectedUri ->
      scope.launch {
        operationStatus = if (export) BackupOperationStatus.Exporting else BackupOperationStatus.Importing
        try {
          if (export) {
            val output = context.contentResolver.openOutputStream(selectedUri)
              ?: error("Could not open the selected destination.")
            repository.exportTo(output)
            operationStatus = BackupOperationStatus.Exported
          } else {
            val input = context.contentResolver.openInputStream(selectedUri)
              ?: error("Could not open the selected backup.")
            val result = repository.importFrom(input)
            operationStatus = BackupOperationStatus.Imported(result.restoredNotes, result.restoredTags)
          }
        } catch (error: BackupFormatException) {
          operationStatus = BackupOperationStatus.Invalid
        } catch (error: Exception) {
          Log.w("Backup", "Backup operation failed", error)
          operationStatus = BackupOperationStatus.Error
        } finally {
          busy = false
        }
      }
    }
  }

  val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) {
    handle(it, export = true)
  }
  val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) {
    handle(it, export = false)
  }

  SettingsScreen(
    aiReadiness = aiState.readiness,
    modelPacks = aiState.packs,
    indexState = indexState,
    onReindex = { if (!busy && !indexViewModel.isRunning()) indexViewModel.start() },
    onCancelReindex = indexViewModel::cancel,
    onRetryIndexObservation = indexViewModel::retryObservation,
    onBack = onBack,
    onOpenAiSetup = onOpenAiSetup,
    onExportBackup = {
      if (!busy && !indexViewModel.isRunning()) { busy = true; exportLauncher.launch("thoughts-backup.zip") }
    },
    onImportBackup = {
      if (!busy && !indexViewModel.isRunning()) { busy = true; importLauncher.launch(arrayOf("application/zip", "application/octet-stream")) }
    },
    backupBusy = busy,
    backupMessage = message,
    language = language,
    onSelectLanguage = onSelectLanguage,
    languageWriteFailed = languageWriteFailed,
    onRetryLanguage = onRetryLanguage,
  )
}

private sealed interface BackupOperationStatus {
  data object Exporting : BackupOperationStatus
  data object Importing : BackupOperationStatus
  data object Exported : BackupOperationStatus
  data class Imported(val notes: Int, val tags: Int) : BackupOperationStatus
  data object Invalid : BackupOperationStatus
  data object IndexBusy : BackupOperationStatus
  data object Error : BackupOperationStatus
}

/** A cancelled SAF picker returns null; it must not start an operation. */
internal inline fun <T : Any> runIfBackupUriSelected(
  uri: T?,
  indexRunning: Boolean = false,
  onBlocked: () -> Unit = {},
  operation: (T) -> Unit,
) {
  if (uri == null) return
  if (indexRunning) onBlocked() else operation(uri)
}
