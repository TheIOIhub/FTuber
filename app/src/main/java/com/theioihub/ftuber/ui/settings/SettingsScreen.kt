@file:Suppress("FunctionName")

package com.theioihub.ftuber.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.theioihub.ftuber.R
import com.theioihub.ftuber.ui.common.UiState
import com.theioihub.ftuber.ui.theme.FTuberGreen

/** Settings index: six sections, matching the recon list order. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsHomeScreen(
    onSection: (String) -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = { BackIcon(onBack) },
            )
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(padding)
                    .padding(horizontal = 16.dp),
        ) {
            SettingsRows.SECTION_KEYS.forEach { key ->
                Row(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSection(key) }
                            .padding(vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SectionIcon(key)
                    Spacer(Modifier.width(20.dp))
                    Text(
                        text = stringResource(sectionTitleRes(key)),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = FTuberGreen)
                }
            }
        }
    }
}

/** One section's rows. Selection lives in the ViewModel so switching keeps the repository state. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSectionScreen(
    section: String,
    onBack: () -> Unit,
) {
    val viewModel: SettingsViewModel = hiltViewModel()
    val context = LocalContext.current
    LaunchedEffect(section) { viewModel.section(section) }
    val state by viewModel.state.collectAsState()
    val captionSettingsLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    val pendingIntent by viewModel.pendingIntent.collectAsState()
    LaunchedEffect(pendingIntent) {
        val action = pendingIntent ?: return@LaunchedEffect
        try {
            captionSettingsLauncher.launch(Intent(action))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, R.string.settings_caption_unavailable, Toast.LENGTH_SHORT).show()
        } finally {
            viewModel.consumePendingIntent()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(sectionTitleRes(section))) },
                navigationIcon = { BackIcon(onBack) },
            )
        },
    ) { padding ->
        when (val current = state) {
            UiState.Loading ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            is UiState.Error ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.error_load))
                }
            is UiState.Success ->
                Column(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(padding)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    if (section == SettingsRows.DOWNLOAD) {
                        Text(
                            text = stringResource(R.string.settings_download_banner),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                    }
                    current.data.forEach { row ->
                        headerRes(section, row.key)?.let { header ->
                            Text(
                                text = stringResource(header),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        RowBody(
                            row = row,
                            onToggle = viewModel::onToggle,
                            onChoice = viewModel::onChoice,
                            onAction = viewModel::onAction,
                            onIntent = viewModel::onIntent,
                        )
                        Spacer(Modifier.height(16.dp))
                    }
                }
        }
    }
}

@Composable
private fun BackIcon(onBack: () -> Unit) {
    IconButton(onClick = onBack) {
        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.settings_back))
    }
}

@Composable
private fun SectionIcon(key: String) {
    val tint = FTuberGreen
    when (key) {
        SettingsRows.VIDEO_AUDIO -> Icon(Icons.Filled.Headphones, contentDescription = null, tint = tint)
        SettingsRows.APPEARANCE -> Icon(Icons.Filled.Palette, contentDescription = null, tint = tint)
        SettingsRows.HISTORY_CACHE -> Icon(Icons.Filled.History, contentDescription = null, tint = tint)
        SettingsRows.CONTENT -> Icon(Icons.Filled.Description, contentDescription = null, tint = tint)
        SettingsRows.NOTIFICATIONS -> Icon(Icons.Filled.Notifications, contentDescription = null, tint = tint)
        SettingsRows.DOWNLOAD -> Icon(Icons.Filled.Download, contentDescription = null, tint = tint)
    }
}

private fun sectionTitleRes(section: String): Int =
    when (section) {
        SettingsRows.VIDEO_AUDIO -> R.string.settings_video_audio
        SettingsRows.APPEARANCE -> R.string.settings_appearance
        SettingsRows.HISTORY_CACHE -> R.string.settings_history_cache
        SettingsRows.CONTENT -> R.string.settings_content
        SettingsRows.NOTIFICATIONS -> R.string.settings_notifications
        SettingsRows.DOWNLOAD -> R.string.settings_download
        else -> R.string.settings_title
    }

private fun headerRes(
    section: String,
    key: String,
): Int? =
    when {
        section == SettingsRows.VIDEO_AUDIO && key == "preview_thumbnails" -> R.string.settings_behavior_header
        section == SettingsRows.HISTORY_CACHE && key == "clear_cached_metadata" -> R.string.settings_clear_data_header
        section == SettingsRows.NOTIFICATIONS && key == "notification_action_1" ->
            R.string.settings_notification_actions_hint
        else -> null
    }

@Composable
private fun RowBody(
    row: SettingRow,
    onToggle: (String, Boolean) -> Unit,
    onChoice: (String, String) -> Unit,
    onAction: (String) -> Unit,
    onIntent: (String) -> Unit,
) {
    when (row) {
        is SettingRow.Toggle -> ToggleRow(row, onToggle)
        is SettingRow.Choice -> ChoiceRow(row, onChoice)
        is SettingRow.Action -> ActionRow(row, onAction)
        is SettingRow.IntentAction -> IntentRow(row, onIntent)
        is SettingRow.Unavailable -> UnavailableRow(row)
    }
}

@Composable
private fun RowText(
    rowKey: String,
    fallback: String,
) {
    Text(
        text = SettingsRows.titleRes(rowKey)?.let { stringResource(it) } ?: fallback,
        style = MaterialTheme.typography.bodyLarge,
    )
}

@Composable
private fun RowDetail(key: String) {
    SettingsRows.detailRes(key)?.let { res ->
        Text(
            text = stringResource(res),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ToggleRow(
    row: SettingRow.Toggle,
    onToggle: (String, Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            RowText(row.key, row.title)
            RowDetail(row.key)
        }
        Switch(
            checked = row.checked,
            onCheckedChange = { onToggle(row.key, it) },
            enabled = row.enabled,
        )
    }
}

@Composable
private fun ChoiceRow(
    row: SettingRow.Choice,
    onChoice: (String, String) -> Unit,
) {
    var showOptions by remember { mutableStateOf(false) }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(enabled = row.enabled) { showOptions = true }
                .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            RowText(row.key, row.title)
            RowDetail(row.key)
            Text(
                text = SettingsRows.optionTitleRes(row.value)?.let { stringResource(it) } ?: SettingsRows.optionLabel(row.value),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    if (showOptions) {
        AlertDialog(
            onDismissRequest = { showOptions = false },
            title = { Text(SettingsRows.titleRes(row.key)?.let { stringResource(it) } ?: row.title) },
            text = {
                Column {
                    row.options.forEach { option ->
                        TextButton(
                            onClick = {
                                onChoice(row.key, option)
                                showOptions = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text =
                                    SettingsRows.optionTitleRes(option)?.let { stringResource(it) }
                                        ?: SettingsRows.optionLabel(option),
                                color =
                                    if (option == row.value) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOptions = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun ActionRow(
    row: SettingRow.Action,
    onAction: (String) -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.settings_clear_confirm_title)) },
            text = { Text(stringResource(R.string.settings_clear_confirm_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirm = false
                        onAction(row.key)
                    },
                ) {
                    Text(stringResource(R.string.settings_clear_confirm_button))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable {
                    if (row.confirmation) {
                        confirm = true
                    } else {
                        onAction(row.key)
                    }
                }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            RowText(row.key, row.title)
            RowDetail(row.key)
        }
    }
}

/** Intent rows only emit a handoff: they never write or read a persisted value here. */
@Composable
private fun IntentRow(
    row: SettingRow.IntentAction,
    onIntent: (String) -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable { onIntent(row.key) }
                .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            RowText(row.key, row.title)
            RowDetail(row.key)
        }
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = FTuberGreen)
    }
}

/** Unavailable rows are visually disabled and always carry an explicit label. */
@Composable
private fun UnavailableRow(row: SettingRow.Unavailable) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(enabled = false, onClick = {})
                .alpha(0.6f)
                .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            RowText(row.key, row.title)
            RowDetail(row.key)
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.unavailable),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
