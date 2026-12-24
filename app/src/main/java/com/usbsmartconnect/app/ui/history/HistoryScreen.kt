package com.usbsmartconnect.app.ui.history

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.usbsmartconnect.app.R
import com.usbsmartconnect.app.domain.model.HistoryEntry
import com.usbsmartconnect.app.domain.model.HistoryResult
import com.usbsmartconnect.app.ui.components.ConfirmDialog
import com.usbsmartconnect.app.ui.components.Section
import com.usbsmartconnect.app.ui.components.label
import com.usbsmartconnect.app.ui.components.message
import com.usbsmartconnect.app.ui.theme.LocalStatusColors

@Composable
fun HistoryScreen(entries: List<HistoryEntry>, onClear: () -> Unit) {
    if (entries.isEmpty()) {
        Box(
            Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                stringResource(R.string.history_empty),
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    var confirm by rememberSaveable { mutableStateOf(false) }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item { TextButton({ confirm = true }) { Text(stringResource(R.string.history_clear)) } }
        items(entries) { Box(Modifier.widthIn(max = 640.dp)) { Entry(it) } }
    }
    if (confirm) {
        ConfirmDialog(
            stringResource(R.string.settings_clear),
            stringResource(R.string.settings_clear_text),
            onDismiss = { confirm = false },
            onConfirm = onClear,
        )
    }
}

@Composable
private fun Entry(entry: HistoryEntry) = Section {
    val colors = LocalStatusColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
    ) {
        Text(
            DateUtils.formatDateTime(
                LocalContext.current,
                entry.time,
                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_NUMERIC_DATE,
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(stringResource(entry.type.label), style = MaterialTheme.typography.bodyLarge)
        if (entry.result != null) {
            val parts = listOfNotNull(entry.result.label, entry.method?.label).map { stringResource(it) }
            Text(
                parts.joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium,
                color = when (entry.result) {
                    HistoryResult.VERIFIED -> colors.ok
                    HistoryResult.UNVERIFIED -> colors.warning
                    HistoryResult.FAILED -> colors.error
                },
            )
        }
        entry.error?.let { Text(stringResource(it.message), style = MaterialTheme.typography.bodyMedium) }
        entry.detail?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
