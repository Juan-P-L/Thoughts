package com.thoughts.app.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
    SettingsSection(R.string.settings_section_appearance, R.string.settings_section_appearance_body),
    SettingsSection(R.string.settings_section_about, R.string.settings_section_about_body),
  )

/**
 * Nested placeholder reachable from the Notes top app bar. The sections mirror DESIGN.md; their
 * controls arrive with the features that own them.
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
      modifier = Modifier.fillMaxSize().consumeWindowInsets(innerPadding),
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
            Row(modifier = Modifier.padding(horizontal = 16.dp)) {
              TextButton(
                onClick = onOpenAiSetup,
                modifier = Modifier.testTag("settings_ai_setup"),
              ) {
                Text(stringResource(R.string.settings_open_ai_setup))
              }
            }
          }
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
            Row(modifier = Modifier.padding(horizontal = 16.dp)) {
              TextButton(onClick = onExportBackup, enabled = !backupBusy) {
                Text(stringResource(R.string.backup_export))
              }
              TextButton(onClick = onImportBackup, enabled = !backupBusy) {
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
    }
  }
}
