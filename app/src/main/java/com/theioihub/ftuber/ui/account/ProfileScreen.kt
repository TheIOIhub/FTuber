@file:Suppress("FunctionName")

package com.theioihub.ftuber.ui.account

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import coil.compose.AsyncImage
import com.theioihub.ftuber.R
import com.theioihub.ftuber.domain.model.Account
import com.theioihub.ftuber.domain.model.AccountState
import com.theioihub.ftuber.ui.settings.ProfileRows
import com.theioihub.ftuber.ui.settings.SettingRow
import com.theioihub.ftuber.ui.settings.isEnabled
import com.theioihub.ftuber.ui.theme.FTuberGreen

/** Profile tab is the Step 2 Акаунт section: identity header plus sign-in / sign-out. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProfileScreen(
    onSignIn: () -> Unit,
    onHistory: () -> Unit,
    onNotifications: () -> Unit,
    onSettings: () -> Unit,
    onDataSafety: () -> Unit,
) {
    val viewModel: ProfileViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()
    val needsSignIn by viewModel.needsSignIn.collectAsState()
    val context = LocalContext.current
    var confirmSignOut by remember { mutableStateOf(false) }

    if (confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text(stringResource(R.string.profile_sign_out_title)) },
            text = { Text(stringResource(R.string.profile_sign_out_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmSignOut = false
                        viewModel.signOut()
                    },
                ) {
                    Text(stringResource(R.string.profile_sign_out_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.profile_account)) })
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(padding)
                    .padding(16.dp),
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    when (val current = state) {
                        AccountState.SignedOut -> Unit

                        is AccountState.Expired -> {
                            Text(
                                text = stringResource(R.string.profile_expired),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(Modifier.height(12.dp))
                            ProfileIdentity(current.account, current)
                            Spacer(Modifier.height(12.dp))
                        }

                        is AccountState.SignedIn -> {
                            ProfileIdentity(current.account, current)
                            Spacer(Modifier.height(12.dp))
                        }
                    }
                    // Signed-out and expired sessions both offer an explicit re-sign-in action.
                    if (needsSignIn) {
                        AccountRow(label = stringResource(R.string.profile_sign_in), onClick = onSignIn)
                    }
                    if (state !is AccountState.SignedOut) {
                        AccountRow(
                            label = stringResource(R.string.profile_sign_out),
                            onClick = { confirmSignOut = true },
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    AccountRow(label = stringResource(R.string.account_history), onClick = onHistory)
                    AccountRow(label = stringResource(R.string.account_notifications), onClick = onNotifications)
                    AccountRow(label = stringResource(R.string.settings_title), onClick = onSettings)
                }
            }
            Spacer(Modifier.height(12.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(horizontal = 16.dp)) {
                    ProfileRows.rows().forEach { row ->
                        when (row) {
                            is SettingRow.Unavailable -> ProfileUnavailableRow(row)
                            is SettingRow.Action ->
                                ProfileActionRow(
                                    row = row,
                                    onShare = {
                                        val appName = context.getString(R.string.app_name)
                                        val intent =
                                            Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, ProfileRows.shareText(appName))
                                            }
                                        context.startActivity(Intent.createChooser(intent, appName))
                                    },
                                    onDataSafety = onDataSafety,
                                )
                            else -> Unit
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ProfileIdentity(
    account: Account,
    state: AccountState,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val avatarUrl = account.avatarUrl
        if (avatarUrl.isNullOrEmpty()) {
            Icon(
                Icons.Filled.AccountCircle,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = FTuberGreen,
            )
        } else {
            AsyncImage(
                model = avatarUrl,
                contentDescription = null,
                modifier = Modifier.size(56.dp).clip(CircleShape),
            )
        }
        Spacer(Modifier.size(16.dp))
        Column {
            Text(
                profileDisplayName(
                    state,
                    account,
                    stringResource(R.string.profile_signed_in),
                    stringResource(R.string.profile_guest),
                ),
                style = MaterialTheme.typography.titleMedium,
            )
            account.email?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AccountRow(
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = FTuberGreen)
    }
}

/** A real utility row: only the share and data-safety keys are ever emitted here. */
@Composable
private fun ProfileActionRow(
    row: SettingRow.Action,
    onShare: () -> Unit,
    onDataSafety: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(enabled = row.isEnabled) {
                    when (row.key) {
                        ProfileRows.SHARE -> onShare()
                        ProfileRows.DATA_SAFETY -> onDataSafety()
                    }
                }.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = ProfileRows.titleRes(row.key)?.let { stringResource(it) } ?: row.title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = FTuberGreen)
    }
}

/** Unavailable rows are disabled and always carry an explicit «Недоступно» label. */
@Composable
private fun ProfileUnavailableRow(row: SettingRow.Unavailable) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(enabled = false, onClick = {})
                .alpha(0.6f)
                .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = ProfileRows.titleRes(row.key)?.let { stringResource(it) } ?: row.title,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(R.string.unavailable),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
