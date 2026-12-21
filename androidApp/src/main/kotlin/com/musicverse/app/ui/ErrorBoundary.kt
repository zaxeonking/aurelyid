package com.musicverse.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.musicverse.app.R
import com.musicverse.app.designsystem.Bloub
import com.musicverse.app.designsystem.BloubMood
import com.musicverse.shared.core.error.MvError

/**
 * Padanan "error boundary" yang JUJUR (D7-3): menampilkan state galat dari state holder, atau [content] bila tidak
 * ada galat. Ia TIDAK menangkap exception komposisi (Compose tidak mengizinkannya); itu tugas `launchGuarded`
 * (galat jadi state) dan [RedactingCrashHandler] (pencatatan).
 */
@Composable
fun ErrorBoundary(
    error: MvError?,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val messageRes = error?.messageResOrNull()
    if (messageRes == null) {
        content()
        return
    }
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Bloub(BloubMood.Alert, size = 72.dp, body = MaterialTheme.colorScheme.error)
        Text(stringResource(messageRes))
        if (onRetry != null) {
            Button(onClick = onRetry) { Text(stringResource(R.string.action_retry)) }
        }
    }
}
