package com.thoughts.app.ui.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.thoughts.app.R

/**
 * License section: the verbatim Gemma notice, the terms link, and either the acceptance checkbox or
 * the recorded-acceptance row. Checking the box is local UI state; acceptance is persisted only when
 * the user starts the download.
 */
@Composable
fun LicenseAcceptanceSection(
  accepted: Boolean,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  modifier: Modifier = Modifier,
) {
  val uriHandler = LocalUriHandler.current

  Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(
      text = stringResource(R.string.ai_setup_section_license),
      style = MaterialTheme.typography.titleMedium,
      color = MaterialTheme.colorScheme.onSurface,
    )
    Text(text = stringResource(R.string.ai_setup_license_scope), style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("ai_setup_license_scope"))
    Text(
      text = stringResource(R.string.ai_setup_license_notice),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.testTag("ai_setup_license_notice"),
    )
    TextButton(
      onClick = {
        // A device with no browser handler must not crash the setup screen; the notice text itself
        // contains the URL.
        runCatching { uriHandler.openUri(GEMMA_TERMS_URL) }
      },
      modifier = Modifier.testTag("ai_setup_license_link"),
    ) {
      Text(text = stringResource(R.string.ai_setup_license_link))
    }

    if (accepted) {
      Text(
        text = stringResource(R.string.ai_setup_license_accepted),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.testTag("ai_setup_license_accepted"),
      )
    } else {
      Row(
        modifier =
          Modifier.fillMaxWidth()
            .toggleable(
              value = checked,
              role = Role.Checkbox,
              onValueChange = onCheckedChange,
            )
            .testTag("ai_setup_license_checkbox")
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(
          text = stringResource(R.string.ai_setup_license_accept),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      if (!checked) {
        Text(
          text = stringResource(R.string.ai_setup_license_required),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.testTag("ai_setup_license_required"),
        )
      }
    }
  }
}

private const val GEMMA_TERMS_URL = "https://gemma.ai/resources/terms"
