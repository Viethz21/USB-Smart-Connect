package com.usbsmartconnect.app.ui.onboarding

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.usbsmartconnect.app.R
import com.usbsmartconnect.app.core.permissions.PermissionSnapshot
import com.usbsmartconnect.app.ui.components.Page
import com.usbsmartconnect.app.ui.components.Section
import com.usbsmartconnect.app.ui.permissions.AccessibilityCard
import com.usbsmartconnect.app.ui.permissions.BackgroundCards
import com.usbsmartconnect.app.ui.permissions.NotificationCard
import com.usbsmartconnect.app.ui.permissions.PermissionActions

@Composable
fun OnboardingScreen(permissions: PermissionSnapshot, actions: PermissionActions, onDone: () -> Unit) = Page {
    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium)
    Text(stringResource(R.string.onboarding_intro), style = MaterialTheme.typography.bodyLarge)
    Info(R.string.onboarding_how, R.string.onboarding_how_text)
    Info(R.string.onboarding_limits, R.string.onboarding_limits_text)
    Text(stringResource(R.string.onboarding_permissions), style = MaterialTheme.typography.titleLarge)
    Text(
        stringResource(R.string.onboarding_later),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    NotificationCard(permissions, actions)
    AccessibilityCard(permissions, actions)
    BackgroundCards(permissions, actions)
    Button(
        onDone,
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
    ) { Text(stringResource(R.string.onboarding_done)) }
}

@Composable
private fun Info(title: Int, text: Int) = Section(stringResource(title)) {
    Text(
        stringResource(text),
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        style = MaterialTheme.typography.bodyMedium,
    )
}
