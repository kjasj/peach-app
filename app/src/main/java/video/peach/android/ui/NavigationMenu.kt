package video.peach.android.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import video.peach.android.data.AppNavigation

private fun sectionIcon(key: String): ImageVector = when (key) {
    "home" -> Icons.Rounded.VideoLibrary
    "follow" -> Icons.Rounded.Subscriptions
    "jav" -> Icons.Rounded.Movie
    "performers" -> Icons.Rounded.People
    "tags" -> Icons.Rounded.Sell
    "studios" -> Icons.Rounded.Business
    "flagged" -> Icons.Rounded.Flag
    "manage" -> Icons.Rounded.Dashboard
    "playlists" -> Icons.AutoMirrored.Rounded.PlaylistPlay
    "immerse" -> Icons.Rounded.GridView
    else -> Icons.Rounded.Explore
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NavigationMenu(selected: String, close: () -> Unit, select: (String) -> Unit, advanced: () -> Unit) {
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
            item(key = "nav_header", contentType = "header") {
                Text("导航菜单", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(12.dp))
            }
            items(
                items = AppNavigation.primary + AppNavigation.extras,
                key = { it.key },
                contentType = { "nav_item" }
            ) { entry ->
                NavigationDrawerItem(
                    icon = { Icon(sectionIcon(entry.key), contentDescription = null) },
                    label = { Text(entry.title) },
                    selected = selected == entry.key,
                    onClick = { close(); select(entry.key) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.padding(vertical = 2.dp).testTag("nav-${entry.key}")
                )
            }
            item(key = "nav_footer", contentType = "footer") {
                HorizontalDivider(Modifier.padding(vertical = 12.dp))
                Surface(
                    onClick = { close(); advanced() },
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Rounded.Apps, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(
                            "全部功能与工具",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
