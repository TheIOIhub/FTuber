@file:Suppress("FunctionName")

package com.theioihub.ftuber.ui.account

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.theioihub.ftuber.R
import com.theioihub.ftuber.ui.theme.FTuberGreen
import kotlinx.coroutines.delay
import java.net.URI

/** Device-code sign-in. The polling secret stays in the ViewModel; only the user code is shown. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LoginScreen(onBack: () -> Unit) {
    val viewModel: LoginViewModel = hiltViewModel()
    val state by viewModel.state.collectAsState()

    val clipboard = LocalClipboardManager.current
    val uriHandler = LocalUriHandler.current
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        viewModel.start()
        viewModel.signedIn.collect { onBack() }
    }
    LaunchedEffect(copied) {
        if (!copied) return@LaunchedEffect
        delay(2_000L)
        copied = false
    }

    val cancelLogin = {
        viewModel.cancel()
        onBack()
    }
    val verificationUrl = state.verificationUrl.ifEmpty { stringResource(R.string.login_device_url) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.login_title)) },
                navigationIcon = {
                    IconButton(onClick = cancelLogin) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cancel))
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(padding)
                    .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.login_intro),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))

            when {
                state.error != null -> {
                    Text(
                        text = stringResource(R.string.login_error),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(onClick = viewModel::retry) { Text(stringResource(R.string.retry)) }
                }

                state.userCode.isEmpty() -> {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(stringResource(R.string.login_waiting), style = MaterialTheme.typography.bodyMedium)
                }

                else -> {
                    LoginCodeCard(
                        userCode = state.userCode,
                        verificationUrl = verificationUrl,
                        expiresInSeconds = state.expiresInSeconds,
                        copied = copied,
                        onCopy = {
                            clipboard.setText(AnnotatedString(state.userCode))
                            copied = true
                        },
                        onOpenSite = {
                            if (isGoogleDeviceUrl(verificationUrl)) {
                                runCatching { uriHandler.openUri(verificationUrl) }
                            }
                        },
                    )
                }
            }

            Spacer(Modifier.height(24.dp))
            OutlinedButton(onClick = cancelLogin, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}

@Composable
private fun LoginCodeCard(
    userCode: String,
    verificationUrl: String,
    expiresInSeconds: Long,
    copied: Boolean,
    onCopy: () -> Unit,
    onOpenSite: () -> Unit,
) {
    var remaining by remember(userCode, expiresInSeconds) { mutableStateOf(expiresInSeconds.coerceAtLeast(0L)) }
    LaunchedEffect(userCode, expiresInSeconds) {
        while (remaining > 0L) {
            delay(1_000L)
            remaining--
        }
    }

    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.login_code_hint),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = userCode,
                style = MaterialTheme.typography.headlineMedium,
                fontFamily = FontFamily.Monospace,
                color = FTuberGreen,
            )
            IconButton(onClick = onCopy) {
                Icon(Icons.Filled.ContentCopy, contentDescription = stringResource(R.string.login_copy))
            }
            if (copied) {
                Text(stringResource(R.string.login_copied), color = FTuberGreen, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onOpenSite) {
                Text(verificationUrl, color = FTuberGreen)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text =
                    if (remaining > 0L) {
                        stringResource(R.string.login_expires, remaining)
                    } else {
                        stringResource(R.string.login_expired)
                    },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (remaining > 0L) {
                Text(
                    text = stringResource(R.string.login_polling),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Only the known Google device page may be opened from a server-provided URL. */
private fun isGoogleDeviceUrl(url: String): Boolean =
    runCatching { URI(url) }
        .getOrNull()
        ?.host
        ?.let { it == "www.google.com" || it == "google.com" } == true
