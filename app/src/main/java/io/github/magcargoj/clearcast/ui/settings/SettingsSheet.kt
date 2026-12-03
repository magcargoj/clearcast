package io.github.magcargoj.clearcast.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.magcargoj.clearcast.data.prefs.UserSettings
import io.github.magcargoj.clearcast.ui.components.formatStorageSize

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    settings: UserSettings,
    storageBytes: Long,
    onSetAutoDownload: (Boolean) -> Unit,
    onSetWifiOnly: (Boolean) -> Unit,
    onSetAutoDelete: (Boolean) -> Unit,
    onSetSteeringWheelSeeksMinute: (Boolean) -> Unit,
    onRefreshNow: () -> Unit,
    onExportOpml: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )

            SettingSwitchRow(
                title = "Auto-download new episodes",
                subtitle = "Automatically download new episodes as feeds refresh",
                checked = settings.autoDownloadNewEpisodes,
                onCheckedChange = onSetAutoDownload
            )

            SettingSwitchRow(
                title = "Auto-download on Wi-Fi only",
                subtitle = "Manual episode downloads still work on mobile data",
                checked = settings.downloadOnWifiOnly,
                onCheckedChange = onSetWifiOnly
            )

            SettingSwitchRow(
                title = "Auto-delete after listening",
                subtitle = "Immediately remove downloaded audio when finished or marked played",
                checked = settings.autoDeleteAfterListening,
                onCheckedChange = onSetAutoDelete
            )

            SettingSwitchRow(
                title = "Car Next/Prev skips ±1 minute",
                subtitle = "Off = steering-wheel Next/Prev jumps episodes instead",
                checked = settings.steeringWheelSeeksMinute,
                onCheckedChange = onSetSteeringWheelSeeksMinute
            )

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Downloaded storage used", style = MaterialTheme.typography.bodyMedium)
                Text(
                    text = formatStorageSize(storageBytes),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onRefreshNow,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Refresh, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Refresh Feeds")
                }
                OutlinedButton(
                    onClick = onExportOpml,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.FileDownload, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Export OPML")
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, fontWeight = FontWeight.SemiBold)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
