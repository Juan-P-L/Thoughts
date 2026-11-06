package com.thoughts.app.ui.shell

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.navigation3.runtime.NavKey
import com.thoughts.app.AskAi
import com.thoughts.app.Notes
import com.thoughts.app.R
import com.thoughts.app.Transform

/**
 * A top-level destination shown in the bottom navigation bar. Settings is intentionally not part of
 * this list: DESIGN.md allows exactly three primary destinations.
 */
data class TopLevelDestination(
  val route: NavKey,
  @param:StringRes val labelRes: Int,
  @param:DrawableRes val iconRes: Int,
  val testTag: String,
)

val TopLevelDestinations: List<TopLevelDestination> =
  listOf(
    TopLevelDestination(
      route = Notes,
      labelRes = R.string.destination_notes,
      iconRes = R.drawable.ic_notes,
      testTag = "bottom_nav_notes",
    ),
    TopLevelDestination(
      route = Transform,
      labelRes = R.string.destination_transform,
      iconRes = R.drawable.ic_transform,
      testTag = "bottom_nav_transform",
    ),
    TopLevelDestination(
      route = AskAi,
      labelRes = R.string.destination_ask_ai,
      iconRes = R.drawable.ic_ask_ai,
      testTag = "bottom_nav_ask_ai",
    ),
  )

val TopLevelRoutes: List<NavKey> = TopLevelDestinations.map { it.route }

/**
 * Material 3 bottom navigation bar with the three top-level destinations. Icons are decorative
 * because the label already provides the accessible name.
 */
@Composable
fun AppBottomBar(
  selectedRoute: NavKey,
  onSelect: (NavKey) -> Unit,
  modifier: Modifier = Modifier,
) {
  // Explicit tokens from DESIGN.md: emerald marks the selected product destination and the
  // high-emphasis indicator uses the primary container pair. Without this the component falls back
  // to Material's baseline lavender roles.
  val itemColors =
    NavigationBarItemDefaults.colors(
      selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
      selectedTextColor = MaterialTheme.colorScheme.primary,
      indicatorColor = MaterialTheme.colorScheme.primaryContainer,
      unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
      unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
    )

  NavigationBar(modifier = modifier) {
    TopLevelDestinations.forEach { destination ->
      NavigationBarItem(
        selected = destination.route == selectedRoute,
        onClick = { onSelect(destination.route) },
        icon = {
          Icon(
            painter = painterResource(destination.iconRes),
            contentDescription = null,
          )
        },
        label = {
          // Keep labels on one line at 320 dp and 1.3x font scale. The ellipsis only affects the
          // visual line; the full label stays in the semantics tree for TalkBack.
          Text(
            text = stringResource(destination.labelRes),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
          )
        },
        modifier = Modifier.testTag(destination.testTag),
        colors = itemColors,
      )
    }
  }
}
