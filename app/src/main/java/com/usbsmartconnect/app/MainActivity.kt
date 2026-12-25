package com.usbsmartconnect.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.core.os.LocaleListCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.usbsmartconnect.app.core.utils.currentLanguage
import com.usbsmartconnect.app.domain.model.AppSettings
import com.usbsmartconnect.app.ui.MainViewModel
import com.usbsmartconnect.app.ui.dashboard.DashboardScreen
import com.usbsmartconnect.app.ui.diagnostics.DiagnosticsScreen
import com.usbsmartconnect.app.ui.history.HistoryScreen
import com.usbsmartconnect.app.ui.onboarding.OnboardingScreen
import com.usbsmartconnect.app.ui.permissions.PermissionActions
import com.usbsmartconnect.app.ui.permissions.PermissionsScreen
import com.usbsmartconnect.app.ui.settings.SettingsScreen
import com.usbsmartconnect.app.ui.theme.AppTheme
import com.usbsmartconnect.app.ui.theme.isDark
import rikka.shizuku.Shizuku

private enum class Tab(val label: Int, val icon: Int, val inBar: Boolean = true) {
    HOME(R.string.nav_home, R.drawable.ic_home),
    PERMISSIONS(R.string.nav_permissions, R.drawable.ic_shield),
    HISTORY(R.string.nav_history, R.drawable.ic_history),
    SETTINGS(R.string.nav_settings, R.drawable.ic_settings),
    DIAGNOSTICS(R.string.nav_diagnostics, R.drawable.ic_settings, inBar = false),
}

class MainActivity : AppCompatActivity() {
    private val viewModel: MainViewModel by viewModels()
    private val container by lazy { UsbSmartConnectApp.container(this) }
    private val shizukuResult = Shizuku.OnRequestPermissionResultListener { _, _ -> viewModel.refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Shizuku.addRequestPermissionResultListener(shizukuResult)
        val actions = PermissionActions(container.navigator, ::open, viewModel::requestShizuku, viewModel::refresh)
        setContent {
            val settings by viewModel.settings.collectAsStateWithLifecycle()
            settings?.let { Content(it, actions) }
        }
    }

    override fun onStart() {
        super.onStart()
        container.monitor.acquire(this)
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    override fun onStop() {
        container.monitor.release(this)
        super.onStop()
    }

    override fun onDestroy() {
        Shizuku.removeRequestPermissionResultListener(shizukuResult)
        super.onDestroy()
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            startActivity(container.navigator.appInfoIntent())
        } catch (_: SecurityException) {
            startActivity(container.navigator.appInfoIntent())
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun Content(settings: AppSettings, actions: PermissionActions) {
        val permissions by viewModel.permissions.collectAsStateWithLifecycle()
        val dark = settings.theme.isDark()
        LaunchedEffect(dark) {
            WindowCompat.getInsetsController(window, window.decorView).run {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
        AppTheme(dark) {
            if (!settings.onboardingDone) {
                Scaffold { padding ->
                    Box(Modifier.padding(padding)) {
                        OnboardingScreen(permissions, actions, viewModel::finishOnboarding)
                    }
                }
                return@AppTheme
            }
            var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
            BackHandler(tab != Tab.HOME) { tab = Tab.HOME }
            Scaffold(
                topBar = {
                    CenterAlignedTopAppBar({
                        Text(stringResource(if (tab == Tab.HOME) R.string.app_name else tab.label))
                    })
                },
                bottomBar = {
                    NavigationBar {
                        Tab.entries.filter { it.inBar }.forEach { item ->
                            NavigationBarItem(
                                selected = tab == item,
                                onClick = { tab = item },
                                icon = { Icon(painterResource(item.icon), contentDescription = null) },
                                label = { Text(stringResource(item.label)) },
                            )
                        }
                    }
                },
            ) { padding ->
                Box(Modifier.padding(padding)) {
                    when (tab) {
                        Tab.HOME -> {
                            val state by viewModel.connection.collectAsStateWithLifecycle()
                            val running by viewModel.monitorRunning.collectAsStateWithLifecycle()
                            val port by viewModel.port.collectAsStateWithLifecycle()
                            DashboardScreen(
                                state, port, settings, permissions, running,
                                onShare = viewModel::setSharing,
                                onCancel = viewModel::cancelRequest,
                                onDetails = { tab = Tab.DIAGNOSTICS },
                                onMonitoring = viewModel::setMonitoring,
                                onOpenSettings = { container.navigator.tetheringIntent()?.let(::open) },
                            )
                        }
                        Tab.PERMISSIONS -> PermissionsScreen(permissions, actions)
                        Tab.HISTORY -> {
                            val entries by viewModel.history.collectAsStateWithLifecycle()
                            HistoryScreen(entries, viewModel::clearHistory)
                        }
                        Tab.DIAGNOSTICS -> {
                            val state by viewModel.connection.collectAsStateWithLifecycle()
                            val port by viewModel.port.collectAsStateWithLifecycle()
                            val running by viewModel.monitorRunning.collectAsStateWithLifecycle()
                            val service by viewModel.accessibilityConnected.collectAsStateWithLifecycle()
                            val last by viewModel.lastOperation.collectAsStateWithLifecycle()
                            val lines by viewModel.diagnosticLines.collectAsStateWithLifecycle()
                            DiagnosticsScreen(
                                state, port, settings, permissions, service != null, running, last, lines,
                                onDetailed = { on -> viewModel.update { it.copy(detailedDiagnostics = on) } },
                                onClear = viewModel::clearDiagnostics,
                            )
                        }
                        Tab.SETTINGS -> SettingsScreen(
                            settings,
                            language = currentLanguage(),
                            onUpdate = viewModel::update,
                            onLanguage = {
                                AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(it))
                            },
                            onPermissions = { tab = Tab.PERMISSIONS },
                            onDiagnostics = { tab = Tab.DIAGNOSTICS },
                            onReset = viewModel::resetSettings,
                            onClearHistory = viewModel::clearHistory,
                        )
                    }
                }
            }
        }
    }
}
