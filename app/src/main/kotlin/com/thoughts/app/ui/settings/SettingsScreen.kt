package com.thoughts.app.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.RadioButton
import androidx.compose.ui.platform.LocalContext
import com.thoughts.app.domain.settings.AppLanguage
import com.thoughts.app.feature.ai.ModelPackRowUiState
import com.thoughts.app.feature.settings.IndexSettingsState
import com.thoughts.app.domain.index.ReindexPhase
import com.thoughts.app.domain.index.ReindexFailure
import com.thoughts.app.ui.ai.ModelPackRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.thoughts.app.BuildConfig
import com.thoughts.app.R
import com.thoughts.app.domain.setup.AiReadinessSnapshot
import com.thoughts.app.ui.ai.AiCapabilityRow
import com.thoughts.app.ui.ai.bodyRes
import com.thoughts.app.ui.ai.titleRes

private data class SettingsSection(
  @param:StringRes val titleRes: Int,
  @param:StringRes val descriptionRes: Int,
)

private val SettingsSections =
  listOf(
    SettingsSection(R.string.settings_section_ai_readiness, R.string.settings_section_ai_readiness_body),
    SettingsSection(R.string.settings_section_models, R.string.settings_section_models_body),
    SettingsSection(R.string.settings_section_index, R.string.settings_section_index_body),
    SettingsSection(R.string.settings_section_data, R.string.settings_section_data_body),
    SettingsSection(R.string.settings_section_language, R.string.settings_section_language_body),
    SettingsSection(R.string.settings_section_appearance, R.string.settings_section_appearance_body),
  )

/**
 * Nested Settings with observed capability/model/index state and explicit application-owned rebuild.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
  aiReadiness: AiReadinessSnapshot,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
  onOpenAiSetup: () -> Unit = {},
  onExportBackup: () -> Unit = {},
  onImportBackup: () -> Unit = {},
  backupBusy: Boolean = false,
  backupMessage: String? = null,
  modelPacks: List<ModelPackRowUiState> = emptyList(),
  indexState: IndexSettingsState = IndexSettingsState(),
  onReindex: () -> Unit = {},
  onCancelReindex: () -> Unit = {},
  onRetryIndexObservation: () -> Unit = {},
  language: AppLanguage = AppLanguage.ENGLISH,
  onSelectLanguage: (AppLanguage) -> Unit = {},
  languageWriteFailed: Boolean = false,
  onRetryLanguage: () -> Unit = {},
  listState: LazyListState = rememberLazyListState(),
) {
  Scaffold(
    modifier = modifier.fillMaxSize().testTag("settings_screen"),
    topBar = {
      TopAppBar(
        title = { Text(text = stringResource(R.string.settings_title)) },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(
              painter = painterResource(R.drawable.ic_arrow_back),
              contentDescription = stringResource(R.string.action_back),
            )
          }
        },
      )
    },
  ) { innerPadding ->
    LazyColumn(
      state = listState,
      modifier = Modifier.fillMaxSize().consumeWindowInsets(innerPadding).testTag("settings_list"),
      contentPadding =
        PaddingValues(
          top = innerPadding.calculateTopPadding() + 8.dp,
          bottom = innerPadding.calculateBottomPadding() + 8.dp,
        ),
    ) {
      item {
        Text(
          text = stringResource(R.string.settings_intro),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
      }
      items(SettingsSections) { section ->
        if (section.titleRes == R.string.settings_section_ai_readiness) {
          Column {
            ListItem(
              headlineContent = { Text(text = stringResource(section.titleRes)) },
              supportingContent = {
                Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
                  Text(
                    text = stringResource(aiReadiness.readiness.titleRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("settings_ai_state"),
                  )
                  Text(
                    text = stringResource(aiReadiness.readiness.bodyRes()),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  AiCapabilityRow(readiness = aiReadiness.transform, snapshot = aiReadiness)
                  AiCapabilityRow(readiness = aiReadiness.ask, snapshot = aiReadiness)
                }
              },
            )
          }
        } else if (section.titleRes == R.string.settings_section_models) {
          Column {
            ListItem(
              headlineContent = { Text(text = stringResource(section.titleRes)) },
              supportingContent = {
                Text(
                  text = stringResource(section.descriptionRes),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              },
            )
            modelPacks.forEach { row ->
              ModelPackRow(row, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
            }
            Row(modifier = Modifier.padding(horizontal = 16.dp)) {
              TextButton(
                onClick = onOpenAiSetup,
                modifier = Modifier.testTag("settings_ai_setup"),
              ) {
                Text(stringResource(R.string.settings_open_ai_setup))
              }
            }
          }
        } else if (section.titleRes == R.string.settings_section_index) {
          IndexPanel(indexState, backupBusy, onReindex, onCancelReindex, onRetryIndexObservation)
        } else if (section.titleRes == R.string.settings_section_data) {
          Column {
            ListItem(
              headlineContent = { Text(text = stringResource(section.titleRes)) },
              supportingContent = {
                Text(
                  text = stringResource(section.descriptionRes),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              },
            )
            Column(modifier = Modifier.padding(horizontal = 16.dp)) {
              TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = onExportBackup, enabled = !backupBusy && !indexState.run.active) {
                Text(stringResource(R.string.backup_export))
              }
              TextButton(modifier = Modifier.heightIn(min = 48.dp), onClick = onImportBackup, enabled = !backupBusy && !indexState.run.active) {
                Text(stringResource(R.string.backup_import))
              }
            }
            if (backupBusy || backupMessage != null) {
              Text(
                text = backupMessage.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp).testTag("backup_status_message"),
              )
            }
          }
        } else if (section.titleRes == R.string.settings_section_language) {
          Column {
            ListItem(
              headlineContent = { Text(text = stringResource(section.titleRes)) },
              supportingContent = {
                Text(
                  text = stringResource(section.descriptionRes),
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              },
            )
            LanguageRow(
              labelRes = R.string.settings_language_english,
              selected = language == AppLanguage.ENGLISH,
              tag = "settings_language_english",
              onClick = { onSelectLanguage(AppLanguage.ENGLISH) },
            )
            LanguageRow(
              labelRes = R.string.settings_language_spanish,
              selected = language == AppLanguage.SPANISH,
              tag = "settings_language_spanish",
              onClick = { onSelectLanguage(AppLanguage.SPANISH) },
            )
            if (languageWriteFailed) {
              Text(
                text = stringResource(R.string.settings_language_write_error),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                  .testTag("settings_language_write_error")
                  .semantics { liveRegion = LiveRegionMode.Polite },
              )
              TextButton(
                onClick = onRetryLanguage,
                modifier = Modifier.padding(horizontal = 8.dp).heightIn(min = 48.dp)
                  .testTag("settings_language_retry"),
              ) {
                Text(stringResource(R.string.settings_language_retry))
              }
            }
          }
        } else {
          ListItem(
            headlineContent = { Text(text = stringResource(section.titleRes)) },
            supportingContent = {
              Text(
                text = stringResource(section.descriptionRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            },
          )
        }
        HorizontalDivider()
      }
      item {
        ListItem(
          headlineContent = { Text(stringResource(R.string.settings_section_about)) },
          supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(stringResource(R.string.settings_app_version, BuildConfig.VERSION_NAME))
              Text(stringResource(R.string.settings_local_privacy))
              Text(stringResource(R.string.ai_setup_license_scope))
              Text(stringResource(R.string.ai_setup_license_notice))
            }
          },
        )
        HorizontalDivider()
      }
    }
  }
}

@Composable
private fun IndexPanel(
  state: IndexSettingsState,
  backupBusy: Boolean,
  onStart: () -> Unit,
  onCancel: () -> Unit,
  onRetryObservation: () -> Unit,
) {
  val run = state.run
  val statusRes = when (run.phase) {
    ReindexPhase.IDLE -> R.string.settings_index_idle
    ReindexPhase.PREPARING -> R.string.settings_index_preparing
    ReindexPhase.RUNNING -> R.string.settings_index_running
    ReindexPhase.CANCELLING -> R.string.settings_index_cancelling
    ReindexPhase.CANCELLED -> R.string.settings_index_cancelled
    ReindexPhase.COMPLETED -> R.string.settings_index_completed
    ReindexPhase.NO_WORK -> R.string.settings_index_no_work
    ReindexPhase.FAILED -> if (run.failure == ReindexFailure.SETUP_REQUIRED) R.string.settings_index_setup_required else R.string.settings_index_failed
  }
  Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp).testTag("settings_index_panel")) {
    Text(stringResource(R.string.settings_section_index), style = MaterialTheme.typography.titleMedium)
    if (state.loading) Text(stringResource(R.string.settings_index_loading))
    if (state.observationFailed) {
      Text(stringResource(R.string.settings_index_observation_error))
      TextButton(onClick = onRetryObservation, modifier = Modifier.heightIn(min = 48.dp).testTag("settings_index_observation_retry")) {
        Text(stringResource(R.string.settings_index_retry))
      }
    } else if (!state.loading) {
      Text(stringResource(R.string.settings_index_counts, state.counts.total, state.counts.pending, state.counts.indexing, state.counts.indexed, state.counts.failed),
        modifier = Modifier.testTag("settings_index_counts"))
      Text(stringResource(R.string.settings_index_last_full, formattedIndexTime(state.lastFullIndexAt)))
      Text(stringResource(R.string.settings_index_last_activity, formattedIndexTime(state.lastIndexedNoteAt)))
    }
    Text(stringResource(statusRes), modifier = Modifier.padding(top = 8.dp).testTag("settings_index_status")
      .semantics { liveRegion = LiveRegionMode.Polite })
    if (run.total > 0) {
      Text(stringResource(R.string.settings_index_progress, run.processed, run.total, run.indexed, run.failed, run.superseded),
        modifier = Modifier.testTag("settings_index_progress"))
    }
    if (run.active) {
      if (run.total > 0) LinearProgressIndicator(progress = { run.processed.toFloat() / run.total })
      else LinearProgressIndicator()
      TextButton(onClick = onCancel, enabled = run.phase != ReindexPhase.CANCELLING,
        modifier = Modifier.heightIn(min = 48.dp).testTag("settings_index_cancel")) {
        Text(stringResource(R.string.settings_index_cancel))
      }
    } else {
      TextButton(onClick = onStart, enabled = !backupBusy && !state.loading && !state.observationFailed,
        modifier = Modifier.heightIn(min = 48.dp).testTag("settings_index_start")) {
        Text(stringResource(if (run.phase == ReindexPhase.FAILED || run.phase == ReindexPhase.CANCELLED) R.string.settings_index_retry else R.string.settings_index_start))
      }
    }
  }
}

@Composable
private fun formattedIndexTime(timestamp: Long?): String {
  val context = LocalContext.current
  return if (timestamp == null) stringResource(R.string.settings_index_never)
  else android.text.format.DateFormat.getMediumDateFormat(context).format(java.util.Date(timestamp)) +
    " " + android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(timestamp))
}

@Composable
private fun LanguageRow(
  @StringRes labelRes: Int,
  selected: Boolean,
  tag: String,
  onClick: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 48.dp)
      .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
      .testTag(tag)
      .padding(horizontal = 16.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    RadioButton(selected = selected, onClick = null)
    Text(
      text = stringResource(labelRes),
      style = MaterialTheme.typography.bodyLarge,
      modifier = Modifier.padding(start = 16.dp),
    )
  }
}
